package com.errorocc8.smartsttudentbudgettracker.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One statement row, including the synthetic opening-balance row. */
public record AccountBookEntry(LocalDate date, String description, BigDecimal moneyOut,
        BigDecimal moneyIn, BigDecimal balance, String transactionId, boolean openingRow) { }
