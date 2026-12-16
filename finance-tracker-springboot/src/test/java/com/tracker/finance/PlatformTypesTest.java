package com.tracker.finance;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.time.FinancialDates;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.modules.platform.infrastructure.ObjectCipher;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class PlatformTypesTest {
    private final Clock clock=Clock.fixed(Instant.parse("2024-02-29T23:59:59Z"),ZoneOffset.UTC);
    @Test void moneyRejectsNumericJsonAndPreservesExactDecimalArithmetic() {
        JsonMapper mapper=JsonMapper.builder().build();
        assertThat(mapper.readValue("\"0.10\"",Money.class).plus(Money.parse("0.20")).decimal()).isEqualTo("0.30");
        assertThat(mapper.writeValueAsString(Money.parse("999999999.99"))).isEqualTo("\"999999999.99\"");
        for(String json:List.of("1","1.2","true","{}","[]")) assertThatThrownBy(()->mapper.readValue(json,Money.class)).isInstanceOf(Exception.class);
    }
    @Test void amountInputsAndAggregatesHaveDistinctBounds() {
        assertThat(Money.parse("999999999.99").input(false,false).decimal()).isEqualTo("999999999.99");
        assertThat(Money.parse("1000000000").decimal()).isEqualTo("1000000000.00");
        for(String amount:List.of("1000000000","0","-1")) assertThatThrownBy(()->Money.parse(amount).input(false,false)).isInstanceOf(PlatformException.class);
        assertThat(Money.parse("-1.25").input(true,true).decimal()).isEqualTo("-1.25");
        for(String invalid:List.of("1e2","1.001","+1","01","NaN"," 1","1.","100000000000000000")) assertThatThrownBy(()->Money.parse(invalid)).isInstanceOf(PlatformException.class);
    }
    @Test void financialDaysAndMonthsNeverUseUtcMidnightConversion() {
        assertThat(FinancialDates.day("2024-02-29")).isEqualTo(LocalDate.of(2024,2,29));
        assertThat(FinancialDates.month("2024-02").atEndOfMonth()).isEqualTo(LocalDate.of(2024,2,29));
        assertThat(FinancialDates.today(clock,ZoneId.of("Asia/Kolkata"))).isEqualTo(LocalDate.of(2024,3,1));
        for(String invalid:List.of("2023-02-29","2024-2-1","0000-01-01","2024-02-29T00:00:00Z")) assertThatThrownBy(()->FinancialDates.day(invalid)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->FinancialDates.month("2024-13")).isInstanceOf(PlatformException.class);
    }
    @Test void strongEtagsRejectMissingWeakWildcardAndStaleVersions() {
        assertThat(EntityTags.of(3)).isEqualTo("\"3\""); EntityTags.check("\"3\"",3);
        assertThatThrownBy(()->EntityTags.check(null,3)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.status()).isEqualTo(428));
        assertThatThrownBy(()->EntityTags.check("\"2\"",3)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.status()).isEqualTo(412));
        for(String value:List.of("*","W/\"3\"","3","\"0\"","\"9999999999999999999\"")) assertThatThrownBy(()->EntityTags.require(value)).isInstanceOf(PlatformException.class);
    }
    @Test void cursorBindsVisibilityFiltersSortAndExpiry() {
        CursorCodec codec=new CursorCodec(new byte[32],clock);
        String cursor=codec.encode("actor/workspace/date/filter","2024-02-29:uuid");
        assertThat(codec.decode("actor/workspace/date/filter",cursor)).isEqualTo("2024-02-29:uuid");
        assertThatThrownBy(()->codec.decode("another-workspace",cursor)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->codec.decode("actor/workspace/date/filter",cursor+"x")).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->new CursorCodec(new byte[32],Clock.offset(clock,Duration.ofHours(1))).decode("actor/workspace/date/filter",cursor)).isInstanceOf(PlatformException.class);
        assertThat(CursorCodec.limit(null)).isEqualTo(50); assertThat(CursorCodec.limit(100)).isEqualTo(100);
        assertThatThrownBy(()->CursorCodec.limit(101)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->Identifiers.uuid("1-1-1-1-1")).isInstanceOf(PlatformException.class);
    }
    @Test void authenticatedEncryptionRejectsTamperingWrongOwnerAndWrongVersion() {
        byte[] oldKey=new byte[32],newKey=new byte[32]; Arrays.fill(newKey,(byte)7);
        ObjectCipher cipher=new ObjectCipher("v2",Map.of("v1",oldKey,"v2",newKey));
        byte[] plain="synthetic private content".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] encrypted=cipher.encrypt("v1","owner/object/IMPORT/expiry",plain);
        assertThat(cipher.decrypt("v1","owner/object/IMPORT/expiry",encrypted)).isEqualTo(plain);
        assertThat(cipher.encrypt("v1","owner/object/IMPORT/expiry",plain)).isNotEqualTo(encrypted);
        assertThatThrownBy(()->cipher.decrypt("v2","owner/object/IMPORT/expiry",encrypted)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->cipher.decrypt("v1","other-owner/object/IMPORT/expiry",encrypted)).isInstanceOf(PlatformException.class);
        encrypted[encrypted.length-1]^=1;
        assertThatThrownBy(()->cipher.decrypt("v1","owner/object/IMPORT/expiry",encrypted)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->cipher.decrypt("v1","owner",new byte[5])).isInstanceOf(PlatformException.class);
    }
}
