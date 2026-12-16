package com.tracker.finance;

import com.tracker.finance.modules.dataexchange.domain.ExportCsv;
import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ExportCsvTest {
    @Test void protectsFormulaPrefixesAfterWhitespaceUnicodeAndControls(){
        for(String text:List.of("=1+1","+cmd","-123","@SUM(A1)"," \t\r=1","\u00a0+1","\u200b-1","\ufeff@x"))assertThat(ExportCsv.cell(text)).startsWith("\"'");
        assertThat(ExportCsv.cell(new BigDecimal("-12.50"))).isEqualTo("\"-12.50\"");
        assertThat(ExportCsv.cell("ordinary text")).isEqualTo("\"ordinary text\"");assertThat(ExportCsv.cell(" \n")).isEqualTo("\" \n\"");
    }
    @Test void preservesCsvQuotingNullAndExactDecimal()throws Exception{
        var output=new ByteArrayOutputStream();ExportCsv.row(output,Arrays.asList("a,\"b\"\r\nc",null,new BigDecimal("123456789.01")));
        assertThat(output.toString(StandardCharsets.UTF_8)).isEqualTo("\"a,\"\"b\"\"\r\nc\",\"\",\"123456789.01\"\r\n");
        var capped=new ExportCsv.BoundedOutput(output,3);capped.write(new byte[]{1,2});capped.write(3);capped.flush();assertThatThrownBy(()->capped.write(4)).isInstanceOf(ExportCsv.LimitExceeded.class);
        assertThatThrownBy(()->new ExportCsv.BoundedOutput(output,1).write(new byte[]{1,2})).isInstanceOf(ExportCsv.LimitExceeded.class);
        Thread.currentThread().interrupt();try{assertThatThrownBy(()->new ExportCsv.BoundedOutput(output,2).write(1)).isInstanceOf(ExportCsv.LimitExceeded.class);}finally{Thread.interrupted();}
    }
}
