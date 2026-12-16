package com.tracker.finance.modules.dataexchange.domain;

import java.util.Map;

/** Column indexes are explicit and zero based; no locale or direction guessing. */
public record CsvMapping(boolean headerRow, Delimiter delimiter, Integer dateColumn, DateFormat dateFormat,
    Integer descriptionColumn, AmountMode amountMode, Integer amountColumn, Integer directionColumn,
    Integer debitColumn, Integer creditColumn, Integer categoryColumn, Integer referenceColumn,
    Integer currencyColumn, DecimalSeparator decimalSeparator, Map<String,String> directionValues) {
    public enum Delimiter { COMMA, SEMICOLON, TAB }
    public enum DateFormat { YYYY_MM_DD, DD_MM_YYYY, MM_DD_YYYY }
    public enum AmountMode { SIGNED, DIRECTION, DEBIT_CREDIT }
    public enum DecimalSeparator { DOT, COMMA }
}
