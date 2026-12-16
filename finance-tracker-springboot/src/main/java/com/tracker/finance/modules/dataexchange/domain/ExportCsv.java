package com.tracker.finance.modules.dataexchange.domain;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** RFC 4180 encoding. Only typed database numbers bypass spreadsheet text protection. */
public final class ExportCsv {
    private ExportCsv() {}
    public static String cell(Object value) {
        String text = value == null ? "" : value instanceof BigDecimal number ? number.toPlainString() : value.toString();
        if (!(value instanceof Number)) {
            int offset=0;
            while(offset<text.length()) {
                int cp=text.codePointAt(offset);
                if(!Character.isWhitespace(cp)&&!Character.isSpaceChar(cp)&&!Character.isISOControl(cp)&&Character.getType(cp)!=Character.FORMAT)break;
                offset+=Character.charCount(cp);
            }
            if(offset<text.length()&&"=+-@".indexOf(text.charAt(offset))>=0)text="'"+text;
        }
        return "\""+text.replace("\"","\"\"")+"\"";
    }
    public static void row(OutputStream out, List<?> values) throws IOException {
        for(int i=0;i<values.size();i++) {
            if(i>0)out.write(',');
            out.write(cell(values.get(i)).getBytes(StandardCharsets.UTF_8));
        }
        out.write('\r');out.write('\n');
    }
    public static final class LimitExceeded extends RuntimeException {
        public LimitExceeded(){super("Export exceeds the configured byte or row budget");}
    }
    public static final class BoundedOutput extends OutputStream {
        private final OutputStream delegate;private final long maximum;private long count;
        public BoundedOutput(OutputStream delegate,long maximum){this.delegate=delegate;this.maximum=maximum;}
        @Override public void write(int value)throws IOException{reserve(1);delegate.write(value);}
        @Override public void write(byte[] bytes,int offset,int length)throws IOException{reserve(length);delegate.write(bytes,offset,length);}
        private void reserve(int bytes){if(Thread.currentThread().isInterrupted())throw new LimitExceeded();if(count+bytes>maximum)throw new LimitExceeded();count+=bytes;}
        @Override public void flush()throws IOException{delegate.flush();}
    }
}
