package com.example.redTiggerBff.entity;

import lombok.Data;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.*;

@Data
@DynamoDbBean
public class Event {

    public static final String TABLE_NAME = "RedTigersEventsV2";

    private String eventId;
    private String title;
    private String type;
    private String date;
    private String place;
    private String description;
    private Boolean membersOnly;
    private String createdBy;
    private String createdAt;
    private String updatedAt;

    @DynamoDbPartitionKey
    @DynamoDbAttribute("eventId")
    public String getEventId() {
        return eventId;
    }

}