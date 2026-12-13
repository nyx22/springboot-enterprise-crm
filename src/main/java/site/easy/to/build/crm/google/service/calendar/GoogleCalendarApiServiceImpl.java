
package site.easy.to.build.crm.google.service.calendar;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.api.client.http.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import site.easy.to.build.crm.entity.Lead;
import site.easy.to.build.crm.entity.OAuthUser;
import site.easy.to.build.crm.google.model.calendar.*;
import site.easy.to.build.crm.google.util.GoogleApiHelper;
import site.easy.to.build.crm.google.util.TimeDateUtil;
import site.easy.to.build.crm.service.lead.LeadService;
import site.easy.to.build.crm.service.user.OAuthUserService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class GoogleCalendarApiServiceImpl implements GoogleCalendarApiService {

    private static final String API_BASE_URL =
            "https://www.googleapis.com/calendar/v3/calendars/";

    private final OAuthUserService oAuthUserService;
    private final ObjectMapper objectMapper;
    private final LeadService leadService;

    @Autowired
    public GoogleCalendarApiServiceImpl(
            OAuthUserService oAuthUserService,
            ObjectMapper objectMapper,
            LeadService leadService) {
        this.oAuthUserService = oAuthUserService;
        this.objectMapper = objectMapper;
        this.leadService = leadService;
    }

    public EventDisplayList getEvents(String calendarId, OAuthUser oauthUser)
            throws IOException, GeneralSecurityException {

        String accessToken =
                oAuthUserService.refreshAccessTokenIfNeeded(oauthUser);

        HttpRequestFactory requestFactory =
                GoogleApiHelper.createRequestFactory(accessToken);

        GenericUrl eventsUrl =
                new GenericUrl(API_BASE_URL + calendarId + "/events");

        eventsUrl.put("timeMin",
                java.time.format.DateTimeFormatter.ISO_INSTANT.format(
                        java.time.Instant.now()));
        eventsUrl.put("singleEvents", "true");
        eventsUrl.put("orderBy", "startTime");

        HttpRequest request = requestFactory.buildGetRequest(eventsUrl);
        HttpResponse response = request.execute();

        String jsonResponse = response.parseAsString();
        EventList eventList =
                objectMapper.readValue(jsonResponse, EventList.class);

        if (eventList == null || eventList.getItems() == null) {
            return new EventDisplayList(Collections.emptyList());
        }

        List<EventDisplay> eventDisplays = eventList.getItems().stream()
                .filter(this::hasValidStartAndEnd)
                .map(this::convertToEventDisplay)
                .collect(Collectors.toList());

        return new EventDisplayList(eventDisplays);
    }

    private boolean hasValidStartAndEnd(Event event) {
        return event != null
                && hasDateValue(event.getStart())
                && hasDateValue(event.getEnd());
    }

    private boolean hasDateValue(EventDateTime dateTime) {
        return dateTime != null
                && (dateTime.getDateTime() != null
                || dateTime.getDate() != null);
    }

    private EventDisplay convertToEventDisplay(Event event) {
        Map<String, String> startParts =
                extractEventDateTime(event.getStart());

        Map<String, String> endParts =
                extractEventDateTime(event.getEnd());

        return new EventDisplay(
                event.getId(),
                event.getSummary() == null ? "(No title)" : event.getSummary(),
                startParts.get("date"),
                startParts.get("time"),
                endParts.get("date"),
                endParts.get("time"),
                startParts.get("timeZone"),
                event.getAttendees()
        );
    }

    private Map<String, String> extractEventDateTime(
            EventDateTime eventDateTime) {

        if (eventDateTime.getDateTime() != null) {
            Map<String, String> parts =
                    TimeDateUtil.extractDateTime(eventDateTime.getDateTime());

            if (eventDateTime.getTimeZone() != null
                    && eventDateTime.getDateTime() == null) {
                parts.put("timeZone", eventDateTime.getTimeZone());
            }

            return parts;
        }

        LocalDate date = LocalDate.parse(eventDateTime.getDate());

        return Map.of(
                "date", date.toString(),
                "time", "00:00:00",
                "timeZone", eventDateTime.getTimeZone() == null
                        ? "UTC"
                        : eventDateTime.getTimeZone()
        );
    }

    public String createEvent(
            String calendarId,
            OAuthUser oauthUser,
            Event event)
            throws IOException, GeneralSecurityException {

        String accessToken =
                oAuthUserService.refreshAccessTokenIfNeeded(oauthUser);

        HttpRequestFactory requestFactory =
                GoogleApiHelper.createRequestFactory(accessToken);

        GenericUrl createEventUrl =
                new GenericUrl(API_BASE_URL + calendarId
                        + "/events?sendUpdates=all");

        String eventJson = objectMapper.writeValueAsString(event);

        HttpContent content = new ByteArrayContent(
                "application/json",
                eventJson.getBytes(StandardCharsets.UTF_8));

        HttpRequest request =
                requestFactory.buildPostRequest(createEventUrl, content);

        HttpResponse response = request.execute();

        String jsonResponse = response.parseAsString();
        Event createdEvent =
                objectMapper.readValue(jsonResponse, Event.class);

        return createdEvent.getId();
    }

    public Event updateEvent(
            String calendarId,
            OAuthUser oauthUser,
            String eventId,
            Event updatedEvent)
            throws IOException, GeneralSecurityException {

        String accessToken =
                oAuthUserService.refreshAccessTokenIfNeeded(oauthUser);

        updateLead(oauthUser, eventId, "Meeting updated");

        HttpRequestFactory requestFactory =
                GoogleApiHelper.createRequestFactory(accessToken);

        GenericUrl updateEventUrl =
                new GenericUrl(API_BASE_URL + calendarId
                        + "/events/" + eventId + "?sendUpdates=all");

        String eventJson = objectMapper.writeValueAsString(updatedEvent);

        HttpContent content = new ByteArrayContent(
                "application/json",
                eventJson.getBytes(StandardCharsets.UTF_8));

        HttpRequest request =
                requestFactory.buildPutRequest(updateEventUrl, content);

        HttpResponse response = request.execute();

        String jsonResponse = response.parseAsString();

        return objectMapper.readValue(jsonResponse, Event.class);
    }

    public void deleteEvent(
            String calendarId,
            OAuthUser oauthUser,
            String eventId)
            throws IOException, GeneralSecurityException {

        String accessToken =
                oAuthUserService.refreshAccessTokenIfNeeded(oauthUser);

        updateLead(oauthUser, eventId, "Meeting canceled");

        HttpRequestFactory requestFactory =
                GoogleApiHelper.createRequestFactory(accessToken);

        GenericUrl deleteEventUrl =
                new GenericUrl(API_BASE_URL + calendarId
                        + "/events/" + eventId + "?sendUpdates=all");

        HttpRequest request =
                requestFactory.buildDeleteRequest(deleteEventUrl);

        request.execute();
    }

    public EventDisplay getEvent(
            String calendarId,
            OAuthUser oauthUser,
            String eventId)
            throws IOException, GeneralSecurityException {

        String accessToken =
                oAuthUserService.refreshAccessTokenIfNeeded(oauthUser);

        HttpRequestFactory requestFactory =
                GoogleApiHelper.createRequestFactory(accessToken);

        GenericUrl eventsUrl =
                new GenericUrl(API_BASE_URL + calendarId
                        + "/events/" + eventId);

        HttpRequest request =
                requestFactory.buildGetRequest(eventsUrl);

        HttpResponse response = request.execute();

        String jsonResponse = response.parseAsString();

        Event event = objectMapper.readValue(jsonResponse, Event.class);

        if (!hasValidStartAndEnd(event)) {
            throw new IOException(
                    "Google Calendar event is missing valid start or end date.");
        }

        EventDisplay eventDisplay = convertToEventDisplay(event);
        eventDisplay.setTimeZoneLabels(
                TimeDateUtil.getTimeZonesWithLabels());

        return eventDisplay;
    }

    private void updateLead(
            OAuthUser oAuthUser,
            String eventId,
            String status) {

        Lead lead = leadService.findByMeetingId(eventId);

        if (lead != null) {
            lead.setEmployee(oAuthUser.getUser());
            lead.setStatus(status);

            if (status.equals("Meeting canceled")) {
                lead.setMeetingId("");
            } else {
                lead.setMeetingId(eventId);
            }

            leadService.save(lead);
        }
    }
}
