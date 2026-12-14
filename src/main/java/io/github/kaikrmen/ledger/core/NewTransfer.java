package io.github.kaikrmen.ledger.core;

import java.util.List;

public record NewTransfer(String description, String currency, List<Posting> postings) {}
