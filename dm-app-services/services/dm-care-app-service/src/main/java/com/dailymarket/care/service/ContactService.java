package com.dailymarket.care.service;

import com.dailymarket.care.config.CareProperties;
import com.dailymarket.care.domain.ContactTicket;
import com.dailymarket.care.dto.CareDtos.ContactRequest;
import com.dailymarket.care.dto.CareDtos.ContactResult;
import com.dailymarket.care.repository.ContactTicketRepository;
import com.dailymarket.care.repository.TicketCounterRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.security.CurrentUser;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** contact.send: a ticket numbered CS-yyyyMMdd-nnnn from the race-free daily counter; a few per e-mail per 10 minutes. */
@Service
public class ContactService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;
    /** Same rule as the contact_tickets.sender_email CHECK. */
    static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    static final int MIN_MESSAGE = 10;

    private final ContactTicketRepository tickets;
    private final TicketCounterRepository counters;
    private final CareProperties props;
    private final Clock clock;

    public ContactService(ContactTicketRepository tickets, TicketCounterRepository counters, CareProperties props, Clock clock) {
        this.tickets = tickets;
        this.counters = counters;
        this.props = props;
        this.clock = clock;
    }

    static String ticketNumber(LocalDate day, int n) {
        return "CS-" + DAY.format(day) + "-" + String.format("%04d", n);
    }

    /** All field problems at once (400 VALIDATION_FAILED with fields name / email / message), like the storefront form. */
    static void validate(String name, String email, String message) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (name.isEmpty()) fields.put("name", "Enter your name");
        if (!EMAIL.matcher(email).matches()) fields.put("email", "Enter a valid email address");
        if (message.length() < MIN_MESSAGE) fields.put("message", "Write at least 10 characters.");
        if (!fields.isEmpty()) throw ApiException.validation(fields);
    }

    @Transactional
    public ContactResult send(ContactRequest req, CurrentUser user) {
        String name = req.name() == null ? "" : req.name().trim();
        String email = req.email() == null ? "" : req.email().trim();
        String message = req.message() == null ? "" : req.message().trim();
        validate(name, email, message);
        if (tickets.countRecent(email, OffsetDateTime.now(clock).minusMinutes(10)) >= props.contactLimit()) {
            throw new ApiException(ErrorCode.RATE_LIMITED, "RATE_LIMITED", "You've sent a few messages already. We'll reply soon.");
        }
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of(props.zone())));
        ContactTicket t = new ContactTicket();
        t.setTicketNumber(ticketNumber(today, counters.next(today)));
        t.setCustomerId(user.isCustomer() ? user.userId() : null);
        t.setSenderName(name);
        t.setSenderEmail(email);
        t.setMessage(message);
        tickets.save(t);
        return new ContactResult(t.getTicketNumber());
    }
}