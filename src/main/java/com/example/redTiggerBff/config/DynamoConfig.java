package com.example.redTiggerBff.config;

import com.example.redTiggerBff.entity.Member;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
            builder.endpointOverride(URI.create(endpoint));
        }
        // Without keys, the SDK uses its default chain (e.g. an IAM role)
        if (!accessKey.isBlank()) {
            builder.credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(accessKey, secretKey)));
        }
        return builder.build();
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
    public ApplicationRunner createDynamoTableIfMissing(
            DynamoDbClient client,
            DynamoDbTable<Member> memberTable,
            @Value("${app.dynamodb.create-tables:false}") boolean createTables) {
        return args -> {
            if (!createTables) {
                return;
            }

            try {
                client.describeTable(request -> request.tableName(Member.TABLE_NAME));
            } catch (ResourceNotFoundException exception) {
                client.createTable(CreateTableRequest.builder()
                        .tableName(Member.TABLE_NAME)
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
                client.waiter().waitUntilTableExists(
                        request -> request.tableName(Member.TABLE_NAME));
            }
        };
    }
}