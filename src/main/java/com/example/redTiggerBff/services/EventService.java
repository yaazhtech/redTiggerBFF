package com.example.redTiggerBff.services;

import com.example.redTiggerBff.entity.Event;
import com.example.redTiggerBff.model.EventRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class EventService {

    private final DynamoDbTable<Event> eventTable;

    public EventService(DynamoDbTable<Event> eventTable) {
        this.eventTable = eventTable;
    }

    private static final Set<String> EVENT_TYPES =
            Set.of("Networking", "Cricket", "Hackathon");


    // CREATE EVENT
    public Event createEvent(
            EventRequest request,
            String adminEmail
    ) {

        validate(request);

        Event event = new Event();

        event.setEventId(UUID.randomUUID().toString());

        event.setTitle(request.title());
        event.setType(request.type());
        event.setDate(request.date());
        event.setPlace(request.place());
        event.setDescription(request.description());
        event.setMembersOnly(request.membersOnly());

        event.setCreatedBy(adminEmail);
        event.setCreatedAt(Instant.now().toString());

        eventTable.putItem(event);

        return event;
    }


    // GET ALL EVENTS
    public List<Event> getAllEvents() {

        return eventTable.scan()
                .items()
                .stream()
                .sorted(Comparator.comparing(Event::getDate))
                .collect(Collectors.toList());
    }

    // GET EVENT BY ID
    public Event getEventById(String eventId) {

        Event event = eventTable.getItem(
                Key.builder()
                        .partitionValue(eventId)
                        .build()
        );

        if (event == null) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Event not found"
            );
        }

        return event;
    }

    // UPDATE EVENT
    public Event updateEvent(
            String eventId,
            EventRequest request
    ) {

        validate(request);

        Event event = getEventById(eventId);

        mapRequest(event, request);

        event.setUpdatedAt(Instant.now().toString());

        eventTable.putItem(event);

        return event;
    }

    // DELETE EVENT
    public void deleteEvent(String eventId) {

        getEventById(eventId);

        eventTable.deleteItem(
                Key.builder()
                        .partitionValue(eventId)
                        .build()
        );
    }

    private void mapRequest(
            Event event,
            EventRequest request
    ) {

        event.setTitle(request.title().trim());

        event.setType(request.type().trim());

        event.setDate(request.date().trim());

        event.setPlace(request.place().trim());

        event.setDescription(
                request.description() == null
                        ? ""
                        : request.description().trim()
        );

        event.setMembersOnly(request.membersOnly());
    }

    private void validate(EventRequest request) {

        if (!EVENT_TYPES.contains(request.type().trim())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid event type"
            );
        }

        try {

            LocalDate.parse(request.date().trim());

        } catch (DateTimeParseException e) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Date must be in YYYY-MM-DD format"
            );
        }
    }
}