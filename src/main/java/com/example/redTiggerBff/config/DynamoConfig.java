package com.example.redTiggerBff.config;

import com.example.redTiggerBff.entity.Member;
import com.example.redTiggerBff.entity.RegistrationOtp;
import com.example.redTiggerBff.entity.Event;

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

import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClientBuilder;

import software.amazon.awssdk.services.dynamodb.model.*;

import java.net.URI;
import java.util.List;
import java.util.Locale;

@Configuration
public class DynamoConfig {

    @Bean
    public DynamoDbClient dynamoDbClient(
            @Value("${amazon.aws.region}") String region,
            @Value("${DYNAMODB_ENDPOINT}") String endpoint,
            @Value("${amazon.aws.accessKey}") String accessKey,
            @Value("${amazon.aws.secretKey}") String secretKey) {

        DynamoDbClientBuilder builder = DynamoDbClient.builder()
                .region(Region.of(region));

        // Local DynamoDB only when endpoint is provided
        if (endpoint != null && !endpoint.isBlank()) {

            builder.endpointOverride(parseEndpoint(endpoint));

            System.out.println("DynamoDB endpoint: " + endpoint);

        } else {

            System.out.println("Connecting to AWS DynamoDB");
        }

        // Use configured credentials when provided
        if (accessKey != null && !accessKey.isBlank()) {

            if (secretKey == null || secretKey.isBlank()) {
                throw new IllegalArgumentException(
                        "AWS secret key is missing"
                );
            }

            builder.credentialsProvider(
                    StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(
                                    accessKey,
                                    secretKey
                            )
                    )
            );
        } else if (endpoint != null && !endpoint.isBlank()) {
            builder.credentialsProvider(
                    StaticCredentialsProvider.create(
                            AwsBasicCredentials.create("dummy", "dummy")
                    )
            );
        }

        System.out.println("DynamoDB Region: " + region);

        return builder.build();
    }

    static URI parseEndpoint(String endpoint) {

        String value = endpoint.trim();

        if (value.length() >= 2
                && value.startsWith("\"")
                && value.endsWith("\"")) {

            value = value.substring(
                    1, value.length() - 1
            ).trim();
        }

        if (!value.contains("://")) {
            value = "http://" + value;
        }

        URI uri = URI.create(value);

        String scheme = uri.getScheme();

        if (scheme == null
                || !(scheme.toLowerCase(Locale.ROOT).equals("http")
                || scheme.toLowerCase(Locale.ROOT).equals("https"))
                || uri.getHost() == null) {

            throw new IllegalArgumentException(
                    "Invalid DYNAMODB_ENDPOINT"
            );
        }

        return uri;
    }

    @Bean
    public DynamoDbEnhancedClient enhancedClient(
            DynamoDbClient client) {

        return DynamoDbEnhancedClient.builder()
                .dynamoDbClient(client)
                .build();
    }

    @Bean
    public DynamoDbTable<Member> memberTable(
            DynamoDbEnhancedClient enhanced) {

        return enhanced.table(
                Member.TABLE_NAME,
                TableSchema.fromBean(Member.class)
        );
    }

    @Bean
    public DynamoDbTable<RegistrationOtp> registrationOtpTable(
            DynamoDbEnhancedClient enhanced) {

        return enhanced.table(
                RegistrationOtp.TABLE_NAME,
                TableSchema.fromBean(RegistrationOtp.class)
        );
    }

    @Bean
    public DynamoDbTable<Event> eventTable(
            DynamoDbEnhancedClient enhanced) {

        return enhanced.table(
                Event.TABLE_NAME,
                TableSchema.fromBean(Event.class)
        );
    }

//    @Bean
//    @Order(0)
//    public ApplicationRunner createDynamoTableIfMissing(
//            DynamoDbClient client,
//            @Value("${app.dynamodb.create-tables:false}")
//            boolean createTables) {
//
//        return args -> {
//
//            if (!createTables) {
//                return;
//            }
//
//            createTableIfMissing(
//                    client,
//                    Member.TABLE_NAME,
//                    "email"
//            );
//
//            createTableIfMissing(
//                    client,
//                    RegistrationOtp.TABLE_NAME,
//                    "email"
//            );
//
//            createTableIfMissing(
//                    client,
//                    Event.TABLE_NAME,
//                    "eventId"
//            );
//        };
//    }

    private static void createTableIfMissing(
            DynamoDbClient client,
            String tableName,
            String partitionKey) {

        try {

            List<KeySchemaElement> keySchema = client.describeTable(request ->
                    request.tableName(tableName)
            ).table().keySchema();

            boolean hasExpectedPartitionKey = keySchema.stream()
                    .anyMatch(key -> key.keyType() == KeyType.HASH
                            && key.attributeName().equals(partitionKey));
            boolean hasOnlyExpectedKey = keySchema.size() == 1
                    && hasExpectedPartitionKey;

            if (!hasOnlyExpectedKey) {
                throw new IllegalStateException(
                        "DynamoDB table " + tableName
                                + " has key schema " + keySchema
                                + "; expected only partition key "
                                + partitionKey
                                + ". DynamoDB primary keys cannot be changed "
                                + "in place. Migrate or recreate this table "
                                + "after backing up any data."
                );
            }

        } catch (ResourceNotFoundException exception) {

            client.createTable(
                    CreateTableRequest.builder()
                            .tableName(tableName)
                            .attributeDefinitions(
                                    AttributeDefinition.builder()
                                            .attributeName(partitionKey)
                                            .attributeType(
                                                    ScalarAttributeType.S
                                            )
                                            .build()
                            )
                            .keySchema(
                                    KeySchemaElement.builder()
                                            .attributeName(partitionKey)
                                            .keyType(KeyType.HASH)
                                            .build()
                            )
                            .billingMode(
                                    BillingMode.PAY_PER_REQUEST
                            )
                            .build()
            );

            client.waiter().waitUntilTableExists(
                    request -> request.tableName(tableName)
            );

            System.out.println(
                    "DynamoDB table created: " + tableName
            );
        }
    }
//    @Bean
//    @Order(1)
//    public ApplicationRunner verifyDynamoConnection(
//            DynamoDbClient client) {
//
//        return args -> {
//
//            System.out.println("===== DynamoDB Tables =====");
//
//            client.listTablesPaginator()
//                    .tableNames()
//                    .forEach(System.out::println);
//
//            System.out.println("============================");
//        };
//    }
}