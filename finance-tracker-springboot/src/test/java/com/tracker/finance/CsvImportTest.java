package com.tracker.finance;

import com.tracker.finance.modules.dataexchange.application.CsvReader;
import com.tracker.finance.modules.dataexchange.domain.*;
import com.tracker.finance.modules.dataexchange.domain.CsvMapping.*;
import com.tracker.finance.modules.dataexchange.infrastructure.CommonsCsvReader;
import com.tracker.finance.shared.errors.PlatformException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class CsvImportTest {
    private final CsvReader reader=new CommonsCsvReader();
    private byte[] bytes(String value){return value.getBytes(StandardCharsets.UTF_8);}
    private CsvMapping mapping(AmountMode mode,DateFormat date,DecimalSeparator decimal){return new CsvMapping(true,Delimiter.COMMA,0,date,1,mode,2,3,2,3,4,5,6,decimal,Map.of("credit","INCOME","debit","EXPENSE"));}
    @Test void readsQuotedMultilineUnicodeAndBomWithoutExecutingCells(){
        var table=reader.parse(bytes("\ufeffdate,title,amount\r\n2024-01-01,\"घर, groceries\nsecond \"\"line\"\"\",-12.50\r\n2024-01-02,=HYPERLINK(A1),1"),Delimiter.COMMA);
        assertThat(table.headers()).containsExactly("date","title","amount");assertThat(table.rows()).hasSize(2);
        assertThat(table.rows().getFirst().get(1)).isEqualTo("घर, groceries\nsecond \"line\"");assertThat(table.rows().getLast().get(1)).startsWith("=");
        assertThat(reader.parse(bytes("day;title\n2024-01-01;bread"),Delimiter.SEMICOLON).headers()).hasSize(2);
        assertThat(reader.parse(bytes("day\ttitle\n2024-01-01\tbread"),Delimiter.TAB).headers()).hasSize(2);
    }
    @Test void rejectsMalformedEncodingBinaryAndCsvStructure(){
        for(byte[] invalid:List.of(new byte[]{(byte)0xc3,0x28},bytes("a,b\n1,\0")))assertThatThrownBy(()->reader.parse(invalid,Delimiter.COMMA)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.code()).isEqualTo("INVALID_CSV_ENCODING"));
        for(String invalid:List.of("a,b\n1,\"unterminated","a,b\n1,\"closed\"junk","a,a\n1,2",",b\n1,2","a,b",""))assertThatThrownBy(()->reader.parse(bytes(invalid),Delimiter.COMMA)).isInstanceOf(PlatformException.class);
    }
    @Test void enforcesRowsColumnsCellsAndBytesAtBoundaries(){
        assertThat(reader.parse(bytes("a\n"+"x\n".repeat(2000)),Delimiter.COMMA).rows()).hasSize(2000);
        assertThatThrownBy(()->reader.parse(bytes("a\n"+"x\n".repeat(2001)),Delimiter.COMMA)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.code()).isEqualTo("CSV_ROW_LIMIT"));
        assertThat(reader.parse(bytes("a\n"+"x".repeat(2000)),Delimiter.COMMA).rows().getFirst().getFirst()).hasSize(2000);
        assertThatThrownBy(()->reader.parse(bytes("a\n"+"x".repeat(2001)),Delimiter.COMMA)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.code()).isEqualTo("CSV_CELL_LIMIT"));
        String header=String.join(",",java.util.stream.IntStream.range(0,51).mapToObj(i->"c"+i).toList());
        assertThatThrownBy(()->reader.parse(bytes(header+"\n1"),Delimiter.COMMA)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.code()).isEqualTo("CSV_COLUMN_LIMIT"));
        assertThatThrownBy(()->reader.validateEncoding(new byte[CsvReader.MAX_BYTES+1])).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.status()).isEqualTo(413));
    }
    @Test void mappingRequiresExplicitValidColumnsAndDirections(){
        var valid=mapping(AmountMode.DIRECTION,DateFormat.YYYY_MM_DD,DecimalSeparator.DOT);CsvNormalizer.validate(valid,7);
        assertThatThrownBy(()->CsvNormalizer.validate(valid,3)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->CsvNormalizer.validate(null,7)).isInstanceOf(PlatformException.class);
        CsvNormalizer.validate(mapping(AmountMode.SIGNED,DateFormat.MM_DD_YYYY,DecimalSeparator.COMMA),7);
        CsvNormalizer.validate(mapping(AmountMode.DEBIT_CREDIT,DateFormat.DD_MM_YYYY,DecimalSeparator.DOT),7);
    }
    @Test void usesExactMoneyAndStrictSelectedDateDirection(){
        var signed=CsvNormalizer.normalize(List.of("2024-02-29","Groceries","-100.05","","Food","ref","INR"),7,mapping(AmountMode.SIGNED,DateFormat.YYYY_MM_DD,DecimalSeparator.DOT));
        assertThat(signed.errors()).isEmpty();assertThat(signed.values().type()).isEqualTo("EXPENSE");assertThat(signed.values().amount().value()).isEqualByComparingTo("100.05");
        var direction=CsvNormalizer.normalize(List.of("03/04/2024","Salary","1250,10","credit","Salary","","INR"),7,mapping(AmountMode.DIRECTION,DateFormat.DD_MM_YYYY,DecimalSeparator.COMMA));
        assertThat(direction.values().date()).isEqualTo("2024-04-03");assertThat(direction.values().type()).isEqualTo("INCOME");
        var debit=CsvNormalizer.normalize(List.of("04/03/2024","Rent","100","0","Rent","","INR"),7,mapping(AmountMode.DEBIT_CREDIT,DateFormat.MM_DD_YYYY,DecimalSeparator.DOT));assertThat(debit.values().date()).isEqualTo("2024-04-03");assertThat(debit.values().type()).isEqualTo("EXPENSE");
        var credit=CsvNormalizer.normalize(List.of("2024-01-01","Salary","","10","Salary","","INR"),7,mapping(AmountMode.DEBIT_CREDIT,DateFormat.YYYY_MM_DD,DecimalSeparator.DOT));assertThat(credit.values().type()).isEqualTo("INCOME");
    }
    @Test void rowErrorsNeverEchoPrivateValues(){
        var mapping=mapping(AmountMode.SIGNED,DateFormat.YYYY_MM_DD,DecimalSeparator.DOT);
        for(String amount:List.of("0","1e4","1,000","1.001","-9999999999"))assertThat(CsvNormalizer.normalize(List.of("2024-01-01","Private merchant",amount,"","Food","","INR"),7,mapping).errors()).isNotEmpty();
        assertThat(CsvNormalizer.normalize(List.of("2023-02-29","Private merchant","1","","Food","","INR"),7,mapping).errors()).containsExactly("INVALID_DATE");
        assertThat(CsvNormalizer.normalize(List.of("2024-01-01","Private merchant","1","","Food","","USD"),7,mapping).errors()).containsExactly("UNSUPPORTED_CURRENCY");
        assertThat(CsvNormalizer.normalize(List.of("2024-01-01","Private merchant","1","mystery","Food","","INR"),7,mapping(AmountMode.DIRECTION,DateFormat.YYYY_MM_DD,DecimalSeparator.DOT)).errors()).containsExactly("UNMAPPED_DIRECTION");
        assertThat(CsvNormalizer.normalize(List.of("2024-01-01","Private merchant","1","2","Food","","INR"),7,mapping(AmountMode.DEBIT_CREDIT,DateFormat.YYYY_MM_DD,DecimalSeparator.DOT)).errors()).containsExactly("AMBIGUOUS_DEBIT_CREDIT");
        assertThat(CsvNormalizer.normalize(List.of("private"),7,mapping).errors()).containsExactly("CSV_COLUMN_COUNT");
    }
    private CsvMapping changed(String field,Object value){
        var json=tools.jackson.databind.json.JsonMapper.builder().build();
        var tree=json.valueToTree(mapping(AmountMode.DIRECTION,DateFormat.YYYY_MM_DD,DecimalSeparator.DOT));
        ((tools.jackson.databind.node.ObjectNode)tree).set(field,json.valueToTree(value));
        return json.treeToValue(tree,CsvMapping.class);
    }
    @Test void rejectsIncompleteAndAmbiguousMappingBeforeReadingRows(){
        for(String field:List.of("delimiter","dateFormat","amountMode","decimalSeparator","dateColumn","amountColumn","directionValues"))
            assertThatThrownBy(()->CsvNormalizer.validate(changed(field,null),7)).isInstanceOf(PlatformException.class);
        for(var invalid:List.of(changed("headerRow",false),changed("dateColumn",-1),changed("directionValues",Map.of()),changed("directionValues",Map.of(" ","INCOME")),changed("directionValues",Map.of("x".repeat(101),"INCOME")),changed("directionValues",Map.of("credit","TRANSFER"))))
            assertThatThrownBy(()->CsvNormalizer.validate(invalid,7)).isInstanceOf(PlatformException.class);
        var tooMany=new HashMap<String,String>();for(int i=0;i<21;i++)tooMany.put("credit"+i,"INCOME");
        assertThatThrownBy(()->CsvNormalizer.validate(changed("directionValues",tooMany),7)).isInstanceOf(PlatformException.class);
        var nullDirection=new HashMap<String,String>();nullDirection.put("credit",null);
        assertThatThrownBy(()->CsvNormalizer.validate(changed("directionValues",nullDirection),7)).isInstanceOf(PlatformException.class);
        var both=new CsvMapping(true,Delimiter.COMMA,0,DateFormat.YYYY_MM_DD,1,AmountMode.DEBIT_CREDIT,null,null,2,2,null,null,null,DecimalSeparator.DOT,null);
        assertThatThrownBy(()->CsvNormalizer.validate(both,3)).isInstanceOf(PlatformException.class);
    }
    @Test void handlesOptionalColumnsAndRejectsUnusableDescriptionsAndReferences(){
        var simple=new CsvMapping(true,Delimiter.COMMA,0,DateFormat.YYYY_MM_DD,1,AmountMode.SIGNED,2,null,null,null,null,null,null,DecimalSeparator.DOT,null);
        CsvNormalizer.validate(simple,3);
        var positive=CsvNormalizer.normalize(List.of("2024-01-01","Salary","+10.00"),3,simple);
        assertThat(positive.errors()).isEmpty();assertThat(positive.values().reference()).isEmpty();assertThat(positive.values().type()).isEqualTo("INCOME");
        for(String title:List.of(" ","x".repeat(201),"bad\0title"))assertThat(CsvNormalizer.normalize(List.of("2024-01-01",title,"10"),3,simple).errors()).containsExactly("INVALID_TITLE");
        assertThat(CsvNormalizer.normalize(List.of("2024-01-01","Income","10","","Income","r".repeat(101),"INR"),7,mapping(AmountMode.SIGNED,DateFormat.YYYY_MM_DD,DecimalSeparator.DOT)).errors()).containsExactly("REFERENCE_TOO_LONG");
        assertThat(CsvNormalizer.normalize(List.of("2024-01-01","Empty payment","","","","","INR"),7,mapping(AmountMode.DEBIT_CREDIT,DateFormat.YYYY_MM_DD,DecimalSeparator.DOT)).errors()).containsExactly("AMBIGUOUS_DEBIT_CREDIT");
        assertThatThrownBy(()->reader.parse(bytes("a\n1"),null)).isInstanceOf(PlatformException.class);
        assertThat(reader.parse(bytes("a,b\n1"),Delimiter.COMMA).rows().getFirst()).hasSize(1);
    }
}
