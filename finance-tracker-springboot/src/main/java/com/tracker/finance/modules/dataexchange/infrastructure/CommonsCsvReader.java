package com.tracker.finance.modules.dataexchange.infrastructure;

import com.tracker.finance.modules.dataexchange.application.CsvReader;
import com.tracker.finance.modules.dataexchange.domain.CsvMapping.Delimiter;
import com.tracker.finance.shared.errors.PlatformException;
import java.io.*;
import java.nio.charset.*;
import java.util.*;
import org.apache.commons.csv.*;
import org.springframework.stereotype.Component;

/** Input is byte-bounded before decoding; records are consumed incrementally. */
@Component
public final class CommonsCsvReader implements CsvReader {
    private Reader reader(byte[] bytes) {
        if(bytes.length==0)throw PlatformException.invalid("EMPTY_CSV");
        if(bytes.length>MAX_BYTES)throw new PlatformException(413,"UPLOAD_TOO_LARGE","Choose a CSV no larger than 5 MiB.");
        int start=bytes.length>=3&&(bytes[0]&255)==239&&(bytes[1]&255)==187&&(bytes[2]&255)==191?3:0;
        return new InputStreamReader(new ByteArrayInputStream(bytes,start,bytes.length-start),
            StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT));
    }
    public void validateEncoding(byte[] bytes) {
        try(var input=reader(bytes)) {
            char[] buffer=new char[4096];int count;
            while((count=input.read(buffer))!=-1)for(int i=0;i<count;i++)if(buffer[i]==0)throw PlatformException.invalid("INVALID_CSV_ENCODING");
        }catch(IOException ex){throw PlatformException.invalid("INVALID_CSV_ENCODING");}
    }
    public Table parse(byte[] bytes,Delimiter delimiter) {
        if(delimiter==null)throw PlatformException.invalid("CSV_DELIMITER_REQUIRED");
        validateEncoding(bytes);
        char separator=switch(delimiter){case COMMA->',';case SEMICOLON->';';case TAB->'\t';};
        var format=CSVFormat.RFC4180.builder().setDelimiter(separator).setIgnoreEmptyLines(false).setLenientEof(false).get();
        try(var input=reader(bytes);var parser=format.parse(input)) {
            List<String> headers=null;var rows=new ArrayList<List<String>>();
            for(var record:parser) {
                if(record.size()>MAX_COLUMNS)throw PlatformException.invalid("CSV_COLUMN_LIMIT");
                var cells=new ArrayList<String>();
                for(String cell:record){if(cell.length()>MAX_CELL)throw PlatformException.invalid("CSV_CELL_LIMIT");cells.add(cell);}
                if(headers==null){
                    if(cells.isEmpty()||cells.stream().anyMatch(String::isBlank)||new HashSet<>(cells).size()!=cells.size())throw PlatformException.invalid("INVALID_CSV_HEADER");
                    headers=List.copyOf(cells);
                }else{
                    if(rows.size()==MAX_ROWS)throw PlatformException.invalid("CSV_ROW_LIMIT");
                    // Preserve a ragged record for a row-specific error in review.
                    rows.add(List.copyOf(cells));
                }
            }
            if(headers==null||rows.isEmpty())throw PlatformException.invalid("EMPTY_CSV");
            return new Table(headers,List.copyOf(rows));
        }catch(IOException|UncheckedIOException|IllegalArgumentException ex){throw PlatformException.invalid("INVALID_CSV_STRUCTURE");}
    }
}
