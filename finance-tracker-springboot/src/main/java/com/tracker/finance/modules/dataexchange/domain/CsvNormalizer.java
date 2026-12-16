package com.tracker.finance.modules.dataexchange.domain;

import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.time.LocalDate;
import java.time.format.*;
import java.util.*;

public final class CsvNormalizer {
    private CsvNormalizer() {}
    public record Values(String date,String type,Money amount,String title,String category,String reference) {}
    public record Result(Values values,List<String> errors) {}
    public static void validate(CsvMapping m,int columns) {
        if(m==null||!m.headerRow()||m.delimiter()==null||m.dateFormat()==null||m.amountMode()==null||m.decimalSeparator()==null)
            throw PlatformException.invalid("INVALID_CSV_MAPPING");
        required(m.dateColumn(),columns);required(m.descriptionColumn(),columns);
        switch(m.amountMode()){
            case SIGNED -> required(m.amountColumn(),columns);
            case DIRECTION -> {
                required(m.amountColumn(),columns);required(m.directionColumn(),columns);
                if(m.directionValues()==null||m.directionValues().isEmpty()||m.directionValues().size()>20||m.directionValues().entrySet().stream().anyMatch(e->e.getKey()==null||e.getKey().isBlank()||e.getKey().length()>100||e.getValue()==null||!Set.of("INCOME","EXPENSE").contains(e.getValue())))
                    throw PlatformException.invalid("INVALID_DIRECTIONS");
            }
            case DEBIT_CREDIT -> {required(m.debitColumn(),columns);required(m.creditColumn(),columns);if(m.debitColumn().equals(m.creditColumn()))throw PlatformException.invalid("INVALID_CSV_MAPPING");}
        }
        for(Integer column:new Integer[]{m.amountColumn(),m.directionColumn(),m.debitColumn(),m.creditColumn(),m.categoryColumn(),m.referenceColumn(),m.currencyColumn()})if(column!=null)required(column,columns);
    }
    private static void required(Integer column,int columns){if(column==null||column<0||column>=columns)throw PlatformException.invalid("INVALID_CSV_COLUMN");}
    private static String cell(List<String> cells,Integer index){return index==null?"":cells.get(index).strip();}
    private static Money amount(String input,CsvMapping m,boolean signed,boolean zero) {
        String pattern=signed?"[+-]?":"";String decimal=m.decimalSeparator()==CsvMapping.DecimalSeparator.DOT?"\\.":",";
        if(!input.matches(pattern+"[0-9]+(?:"+decimal+"[0-9]{1,2})?"))throw PlatformException.invalid("INVALID_AMOUNT");
        String value=input.replace(',','.');if(value.startsWith("+"))value=value.substring(1);
        return Money.parse(value).input(zero,signed);
    }
    public static Result normalize(List<String> row,int columns,CsvMapping m) {
        if(row.size()!=columns)return new Result(null,List.of("CSV_COLUMN_COUNT"));
        try {
            String pattern=switch(m.dateFormat()){case YYYY_MM_DD->"uuuu-MM-dd";case DD_MM_YYYY->"dd/MM/uuuu";case MM_DD_YYYY->"MM/dd/uuuu";};
            String day=LocalDate.parse(cell(row,m.dateColumn()),DateTimeFormatter.ofPattern(pattern,Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)).toString();
            String title=cell(row,m.descriptionColumn());if(title.isBlank()||title.length()>200||title.codePoints().anyMatch(c->c==0))throw PlatformException.invalid("INVALID_TITLE");
            if(m.currencyColumn()!=null&&!"INR".equals(cell(row,m.currencyColumn())))throw PlatformException.invalid("UNSUPPORTED_CURRENCY");
            Money value;String type;
            switch(m.amountMode()) {
                case SIGNED -> {value=amount(cell(row,m.amountColumn()),m,true,false);type=value.value().signum()<0?"EXPENSE":"INCOME";if(value.value().signum()<0)value=value.negate();}
                case DIRECTION -> {value=amount(cell(row,m.amountColumn()),m,false,false);type=m.directionValues().get(cell(row,m.directionColumn()));if(type==null)throw PlatformException.invalid("UNMAPPED_DIRECTION");}
                case DEBIT_CREDIT -> {
                    String debit=cell(row,m.debitColumn()),credit=cell(row,m.creditColumn());
                    Money d=debit.isEmpty()?Money.parse("0"):amount(debit,m,false,true),c=credit.isEmpty()?Money.parse("0"):amount(credit,m,false,true);
                    if((d.value().signum()>0)==(c.value().signum()>0))throw PlatformException.invalid("AMBIGUOUS_DEBIT_CREDIT");
                    type=d.value().signum()>0?"EXPENSE":"INCOME";value=d.value().signum()>0?d:c;
                }
                default -> throw PlatformException.invalid("INVALID_CSV_MAPPING");
            }
            String reference=cell(row,m.referenceColumn());if(reference.length()>100)throw PlatformException.invalid("REFERENCE_TOO_LONG");
            return new Result(new Values(day,type,value,title,cell(row,m.categoryColumn()),reference),List.of());
        }catch(DateTimeParseException ex){return new Result(null,List.of("INVALID_DATE"));}
        catch(PlatformException ex){return new Result(null,List.of(ex.code()));}
    }
}
