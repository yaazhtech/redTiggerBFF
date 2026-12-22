//package com.example.redTiggerBff.config;
//
//import org.junit.jupiter.api.Test;
//
//import java.net.URI;
//
//import static org.junit.jupiter.api.Assertions.assertEquals;
//import static org.junit.jupiter.api.Assertions.assertThrows;
//
//class DynamoConfigTest {
//
//    @Test
//    void parsesFullDynamoDbEndpoint() {
//        assertEquals(URI.create("http://localhost:8009"),
//                DynamoConfig.parseEndpoint("http://localhost:8009"));
//    }
//
//    @Test
//    void addsHttpSchemeToLocalHostAndPort() {
//        assertEquals(URI.create("http://localhost:8009"),
//                DynamoConfig.parseEndpoint("localhost:8009"));
//    }
//
//    @Test
//    void trimsAccidentalWrappingQuotes() {
//        assertEquals(URI.create("http://localhost:8009"),
//                DynamoConfig.parseEndpoint("\"http://localhost:8009\""));
//    }
//
//    @Test
//    void rejectsEndpointsWithoutAValidHttpHost() {
//        assertThrows(IllegalArgumentException.class, () -> DynamoConfig.parseEndpoint("://"));
//    }
//}
