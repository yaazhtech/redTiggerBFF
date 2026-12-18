package com.example.redTiggerBff.config;

import com.example.redTiggerBff.entity.Member;
import com.example.redTiggerBff.entity.RegistrationOtp;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.ResourceNotFoundException;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClientBuilder;

import java.net.URI;
import java.util.Locale;

@Configuration
public class DynamoConfig {

    @Bean
    public DynamoDbClient dynamoDbClient(
            @Value("${amazon.aws.region}") String region,
            @Value("${amazon.dynamodb.endpoint:}") String endpoint,
            @Value("${amazon.aws.accessKey:}") String accessKey,
            @Value("${amazon.aws.secretKey:}") String secretKey) {

        DynamoDbClientBuilder builder = DynamoDbClient.builder().region(Region.of(region));
        if (!endpoint.isBlank()) {
            builder.endpointOverride(parseEndpoint(endpoint));
        }
        // Without keys, the SDK uses its default chain (e.g. an IAM role)
        if (!accessKey.isBlank()) {
            builder.credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(accessKey, secretKey)));
        }
        return builder.build();
    }

    static URI parseEndpoint(String endpoint) {
        String value = endpoint.trim();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1).trim();
        }
        if (!value.contains("://")) {
            value = "http://" + value;
        }

        URI uri = URI.create(value);
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.toLowerCase(Locale.ROOT).equals("http")
                || scheme.toLowerCase(Locale.ROOT).equals("https")) || uri.getHost() == null) {
            throw new IllegalArgumentException(
                    "DYNAMODB_ENDPOINT must be a URL such as http://localhost:8009 or https://dynamodb.us-west-1.amazonaws.com");
        }
        return uri;
    }

    @Bean
    public DynamoDbEnhancedClient enhancedClient(DynamoDbClient client) {
        return DynamoDbEnhancedClient.builder().dynamoDbClient(client).build();
    }

    @Bean
    public DynamoDbTable<Member> memberTable(DynamoDbEnhancedClient enhanced) {
        return enhanced.table(Member.TABLE_NAME, TableSchema.fromBean(Member.class));
    }

    @Bean
    public DynamoDbTable<RegistrationOtp> registrationOtpTable(DynamoDbEnhancedClient enhanced) {
        return enhanced.table(RegistrationOtp.TABLE_NAME, TableSchema.fromBean(RegistrationOtp.class));
    }




    @Bean
    @Order(0)
    public ApplicationRunner createDynamoTableIfMissing(
            DynamoDbClient client,
            @Value("${app.dynamodb.create-tables:false}") boolean createTables) {
        return args -> {
            if (!createTables) {
                return;
            }

            createTableIfMissing(client, Member.TABLE_NAME);
            createTableIfMissing(client, RegistrationOtp.TABLE_NAME);
        };
    }

    private static void createTableIfMissing(DynamoDbClient client, String tableName) {
        try {
            client.describeTable(request -> request.tableName(tableName));
        } catch (ResourceNotFoundException exception) {
            client.createTable(CreateTableRequest.builder()
                    .tableName(tableName)
                    .attributeDefinitions(AttributeDefinition.builder()
                            .attributeName("email")
                            .attributeType(ScalarAttributeType.S)
                            .build())
                    .keySchema(KeySchemaElement.builder()
                            .attributeName("email")
                            .keyType(KeyType.HASH)
                            .build())
                    .billingMode(BillingMode.PAY_PER_REQUEST)
                    .build());
            client.waiter().waitUntilTableExists(request -> request.tableName(tableName));
        }
    }


}