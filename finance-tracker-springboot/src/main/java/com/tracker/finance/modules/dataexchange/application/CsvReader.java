package com.tracker.finance.modules.dataexchange.application;

import com.tracker.finance.modules.dataexchange.domain.CsvMapping.Delimiter;
import java.util.List;

public interface CsvReader {
    int MAX_BYTES=5*1024*1024, MAX_ROWS=2000, MAX_COLUMNS=50, MAX_CELL=2000;
    record Table(List<String> headers,List<List<String>> rows) {}
    Table parse(byte[] bytes,Delimiter delimiter);
    void validateEncoding(byte[] bytes);
}
