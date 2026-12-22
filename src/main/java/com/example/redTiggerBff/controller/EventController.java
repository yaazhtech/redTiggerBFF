package com.example.redTiggerBff.controller;

import com.example.redTiggerBff.entity.Event;
import com.example.redTiggerBff.model.EventRequest;
import com.example.redTiggerBff.services.EventService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/events")
@RequiredArgsConstructor
public class EventController {

    private final EventService eventService;

    // POST - CREATE EVENT
    @CrossOrigin
    @PostMapping("/createEvent")
    @ResponseStatus(HttpStatus.CREATED)
    public Event createEvent(
            @Valid @RequestBody EventRequest request,
            Authentication authentication
    ) {
        String adminEmail = authentication.getName();
        Event event = eventService.createEvent(
                request,
                adminEmail
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(event).getBody();
    }

    // GET - ALL EVENTS
    @CrossOrigin
    @GetMapping("/getAllAdminEvents")
    public List<Event> getAllEvents() {

        return eventService.getAllEvents();
    }

    // GET - EVENT BY ID
    @CrossOrigin
    @GetMapping("/{eventId}")
    public Event getEventById(
            @PathVariable String eventId
    ) {

        return eventService.getEventById(eventId);
    }

    // PUT - UPDATE EVENT
    @CrossOrigin
    @PutMapping("/{eventId}")
    public Event updateEvent(
            @PathVariable String eventId,
            @Valid @RequestBody EventRequest request
    ) {

        return eventService.updateEvent(
                eventId,
                request
        );
    }

    // DELETE - EVENT
    @CrossOrigin
    @DeleteMapping("delete/{eventId}")
    public Map<String, String> deleteEvent(
            @PathVariable ("eventId") String eventId
    ) {

        eventService.deleteEvent(eventId);

        return Map.of(
                "message",
                "Event deleted successfully"
        );
    }
    //for home page
    @CrossOrigin
    @GetMapping("/allEvents")
    public List<Event> getEvents(
            Authentication authentication
    ) {

        boolean canViewMembersOnly =
                authentication.getAuthorities().stream()
                        .anyMatch(a ->
                                a.getAuthority().equals("ROLE_ADMIN")
                                        || a.getAuthority().equals("ROLE_MEMBER")
                        );

        return eventService.getAllEvents()
                .stream()
                .filter(event ->
                        !Boolean.TRUE.equals(event.getMembersOnly())
                                || canViewMembersOnly
                )
                .toList();
    }
}