package com.acme.tickit.tickitbackend.troubleshooting.application.internal.outboundservices;

import java.util.List;

public interface DuplicateSuggestionModel {
    List<Match> compare(Ticket source, List<Ticket> candidates);

    String name();

    record Ticket(String title, String description) {}
    record Match(int candidateNumber, String reason) {}
}
