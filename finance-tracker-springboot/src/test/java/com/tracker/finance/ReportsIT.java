package com.tracker.finance;

import com.tracker.finance.modules.identity.infrastructure.IdentityPasswords;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.infrastructure.*;
import com.tracker.finance.modules.workspace.infrastructure.InvitationMail;
import com.tracker.finance.shared.identifiers.CursorCodec;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.tracker.finance.modules.ledger.application.*;
import com.tracker.finance.modules.ledger.application.LedgerWriter.*;
import com.tracker.finance.shared.money.Money;
import org.springframework.web.bind.annotation.*;
import static org.assertj.core.api.Assertions.*;

@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"spring.config.location=classpath:application-test.yml","spring.flyway.enabled=true"})
@Testcontainers @Import(ReportsIT.Providers.class)
class ReportsIT {
    static final java.util.concurrent.atomic.AtomicReference<Instant> NOW=new java.util.concurrent.atomic.AtomicReference<>(Instant.now());
    static class ReportClock extends Clock {
        private final ZoneId zone;ReportClock(ZoneId zone){this.zone=zone;}
        @Override public ZoneId getZone(){return zone;}
        @Override public Clock withZone(ZoneId zone){return new ReportClock(zone);}
        @Override public Instant instant(){return NOW.get();}
    }
    static final String PASSWORD="Synthetic workspace phrase 41!",ORIGIN="http://localhost:4173";
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b").withDatabaseName("report_tests").withUsername("synthetic").withPassword("synthetic");
    static final List<EmailSender.Message> SENT=new CopyOnWriteArrayList<>();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p){
        p.add("spring.datasource.url",DATABASE::getJdbcUrl);p.add("spring.datasource.username",DATABASE::getUsername);p.add("spring.datasource.password",DATABASE::getPassword);
        p.add("app.hmac-key-file",()->{try{Path path=Path.of("target/report-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}catch(Exception ex){throw new IllegalStateException(ex);}});
    }
    @TestConfiguration(proxyBeanMethods=false) static class Providers {
        @Bean @Primary Clock reportClock(){return new ReportClock(ZoneOffset.UTC);}
        @Bean RateLimiter rates(JdbcTemplate jdbc,Clock clock){return new JdbcRateLimiter(jdbc,clock,new byte[32]);}
        @Bean ObjectCipher cipher(){return new ObjectCipher("test",Map.of("test",new byte[32]));}
        @Bean CursorCodec cursors(Clock clock){return new CursorCodec(new byte[32],clock);}
        @Bean EmailSender sender(){return message->{SENT.add(message);return "synthetic";};}
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired IdentityPasswords passwords;
    @Autowired JsonMapper json;
    @Autowired JobStore jobs;
    @Autowired InvitationMail mail;
    @Autowired com.tracker.finance.modules.freelance.infrastructure.FreelanceRetention freelanceRetention;
    String hash;
    @BeforeEach void reset(){NOW.set(Instant.now());jdbc.execute("truncate identity_users,spring_session,command_receipts,jobs,outbox_events,rate_limit_windows,platform_audit cascade");SENT.clear();if(hash==null)hash=passwords.encode(PASSWORD);}
    class Browser {
        final UUID actor;
        final String email;
        final HttpClient client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
        Browser(String name,boolean verified)throws Exception {
            actor=UUID.randomUUID();email=name+"@example.invalid";
            jdbc.update("insert into identity_users(id,normalized_email,normalized_username,display_name,password_hash,adult_attested_at,email_verified_at,status) values (?,?,?,?,?,now(),?,?)",actor,email,name,name,hash,verified?java.sql.Timestamp.from(Instant.now()):null,verified?"ACTIVE":"PENDING_VERIFICATION");
            assertThat(write("POST","/auth/login",Map.of("identifier",email,"password",PASSWORD),null,null).statusCode()).isEqualTo(200);
        }
        HttpResponse<String> call(String method,String path,Object body,String key,String etag,String csrf)throws Exception {
            var r=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1"+path)).timeout(Duration.ofSeconds(25)).header("Origin",ORIGIN);
            if(body!=null)r.header("Content-Type","application/json");if(key!=null)r.header("Idempotency-Key",key);if(etag!=null)r.header(etag.equals("*")?"If-None-Match":"If-Match",etag);if(csrf!=null)r.header("X-CSRF-TOKEN",csrf);
            return client.send(r.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());
        }
        HttpResponse<String> get(String path)throws Exception{return call("GET",path,null,null,null,null);}
        HttpResponse<String> write(String method,String path,Object body,String key,String etag)throws Exception {
            String csrf=node(get("/auth/csrf")).get("token").asText();return call(method,path,body,key,etag,csrf);
        }
        HttpResponse<String> post(String path,Object body)throws Exception{return write("POST",path,body,UUID.randomUUID().toString(),null);}
        void recent()throws Exception{assertThat(post("/auth/reauthentication",Map.of("password",PASSWORD)).statusCode()).isEqualTo(200);}
    }
    JsonNode node(HttpResponse<String> r){return json.readTree(r.body());}
    String create(Browser b,String kind)throws Exception {var r=b.post("/workspaces",Map.of("kind",kind,"name",kind+" area","timezone","Asia/Kolkata"));assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return node(r).get("id").asText();}
    String invite(Browser owner,String workspace,String email)throws Exception {
        var r=owner.post("/workspaces/"+workspace+"/invitations",Map.of("email",email));assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return node(r).get("id").asText();
    }
    String token(String email){
        Optional<JobStore.Lease> lease;while((lease=jobs.claim("INVITATION_MAIL")).isPresent()){mail.handle(lease.get().payloadReference(),lease.get());jobs.complete(lease.get());}
        String text=SENT.stream().filter(m->m.recipient().equals(email)).reduce((a,b)->b).orElseThrow().text();
        var matcher=java.util.regex.Pattern.compile("#token=([A-Za-z0-9_-]{43})").matcher(text);assertThat(matcher.find()).isTrue();return matcher.group(1);
    }
    void join(Browser owner,String workspace,Browser member)throws Exception {invite(owner,workspace,member.email);assertThat(member.post("/invitations/acceptance",Map.of("token",token(member.email),"acknowledgedSharedVisibility",true)).statusCode()).isEqualTo(200);}
    String etag(Browser b,String workspace)throws Exception{return b.get("/workspaces/"+workspace).headers().firstValue("ETag").orElseThrow();}
    String accounts(String w){return "/workspaces/"+w+"/accounts";}
    String categories(String w){return "/workspaces/"+w+"/categories";}
    JsonNode account(Browser b,String w,String name,String type,String amount,String date)throws Exception {
        var r=b.post(accounts(w),Map.of("name",name,"type",type,"openingBalance",amount,"openingDate",date));assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return node(r);
    }
    String tag(Browser b,String path)throws Exception{return b.get(path).headers().firstValue("ETag").orElseThrow();}
    UUID category(Browser b,String w,String type)throws Exception {for(var c:node(b.get(categories(w))))if(c.get("applicableTo").asText().equals(type))return UUID.fromString(c.get("id").asText());throw new IllegalStateException();}


    String transactions(String w){return "/workspaces/"+w+"/transactions";}
    String aid(JsonNode a){return a.get("id").asText();}
    Map<String,Object> movement(Browser b,String w,String a,String type,String amount,String date)throws Exception{return Map.of("type",type,"accountId",a,"categoryId",category(b,w,type),"amount",amount,"date",date,"title","Synthetic "+type);}
    JsonNode save(Browser b,String path,Object body)throws Exception{var r=b.post(path,body);assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return node(r);}
    void position(Browser b,String w,String a,String expected)throws Exception{assertThat(node(b.get(accounts(w)+"/"+a)).get("position").asText()).isEqualTo(expected);}
    HttpResponse<String> patch(Browser b,String path,Object body)throws Exception{return b.write("PATCH",path,body,null,tag(b,path));}
    HttpResponse<String> voided(Browser b,String path)throws Exception{return b.write("POST",path+"/void",Map.of("reason","Duplicate entry"),UUID.randomUUID().toString(),tag(b,path));}

    String reports(String w){return "/workspaces/"+w+"/reports";}
    JsonNode summary(Browser b,String w,String from,String to,String account)throws Exception{
        var r=b.get(reports(w)+"/summary?from="+from+"&to="+to+(account==null?"":"&accountId="+account));assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(200);return node(r);
    }
    void amount(JsonNode report,String metric,String expected){assertThat(report.get(metric).get("amount").asText()).isEqualTo(expected);}
    String drill(JsonNode d){
        var fields=new ArrayList<String>();for(String key:List.of("from","to","accountId","categoryId","reportMeasure"))if(d.hasNonNull(key))fields.add(key+"="+d.get(key).asText());
        return transactions(d.get("workspaceId").asText())+"?"+String.join("&",fields);
    }
    void reconcileDrill(Browser b,JsonNode metric)throws Exception{
        String path=drill(metric.get("drillDown"));var page=node(b.get(path));java.math.BigDecimal sum=java.math.BigDecimal.ZERO;
        while(true){for(var item:page.get("items"))sum=sum.add(new java.math.BigDecimal(item.get("reportContribution").asText()));if(!page.hasNonNull("nextCursor"))break;page=node(b.get(path+"&cursor="+URLEncoder.encode(page.get("nextCursor").asText(),java.nio.charset.StandardCharsets.UTF_8)));}
        assertThat(sum).isEqualByComparingTo(metric.get("amount").asText());
    }
    record Business(Browser owner,String w,String root,String client,String bank) {}
    Business business()throws Exception{
        var b=new Browser("freelancer",true);
        String w=create(b,"FREELANCE"),root="/workspaces/"+w;
        return new Business(b,w,root,aid(save(b,root+"/clients",Map.of("name","Studio","email","contact@example.invalid"))),
            aid(account(b,w,"Business bank","BANK","0","2024-01-01")));
    }
    Map<String,Object> invoiceBody(Business f,String ref,String total,boolean draft){
        return Map.of("clientId",f.client,"reference",ref,"issuedDate","2024-02-01","dueDate","2024-02-29","total",total,"draft",draft);
    }
    Map<String,Object> allocation(String id,String cash,String withheld){
        var row=new HashMap<String,Object>(Map.of("invoiceId",id,"cashAmount",cash,"withholdingAmount",withheld));
        if(!withheld.equals("0"))row.put("withholdingDate","2024-02-15");
        return row;
    }

    @Test void businessClassificationReconcilesBudgetsRefundsAndExactPaise()throws Exception{
        var f=business();var b=f.owner;
        String event=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","100.05","2024-02-10")));
        String path=transactions(f.w)+"/"+event+"/business-classification";
        var body=Map.of("nature","OPERATING","businessUsePercent","50","taxReview","NEEDS_REVIEW","reason","Half business use");
        var c=b.write("PATCH",path,body,null,tag(b,path));
        assertThat(c.statusCode()).withFailMessage(c.body()).isEqualTo(200);
        amount(summary(b,f.w,"2024-02-01","2024-02-29",null),"consumption","50.03");position(b,f.w,f.bank,"-100.05");
        for(int i=0;i<2;i++)save(b,transactions(f.w)+"/"+event+"/refunds",Map.of("amount","0.01","date","2024-02-15","reason","Small refund"));
        amount(summary(b,f.w,"2024-02-01","2024-02-29",null),"consumption","50.02");
        assertThat(b.write("PATCH",path,body,null,"\"1\"").statusCode()).isEqualTo(412);
        assertThat(patch(b,path,Map.of("nature","PERSONAL","businessUsePercent","0","taxReview","NOT_DEDUCTIBLE","reason","Private purchase")).statusCode()).isEqualTo(200);
        amount(summary(b,f.w,"2024-02-01","2024-02-29",null),"consumption","0.00");
        assertThat(node(b.get(f.root+"/reports/freelance?from=2024-02-01&to=2024-02-29")).toString()).contains("100.03","PERSONAL_SHARE");
    }
    @Test void businessClaimsShareReceiptCashAndRetainRecoveryHistory()throws Exception{
        var f=business();var b=f.owner;
        String cost=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","1200","2024-02-10")));
        var claim=save(b,f.root+"/reimbursement-claims",Map.of("clientId",f.client,"costEventId",cost,"expectedAmount","1200"));
        String id=aid(claim);
        String invoice=aid(save(b,f.root+"/invoices",invoiceBody(f,"Service","10000",false)));
        var source=Map.of("accountId",f.bank,"date","2024-02-15","title","Combined payment","cashAmount","10200");
        var allocation=Map.of("claimId",id,"cashAmount","1200");
        var body=Map.of("newReceipt",source,"invoiceAllocations",List.of(allocation(invoice,"9000","1000")),"reimbursementAllocations",List.of(allocation));
        var receipt=save(b,f.root+"/receipts",body);String event=receipt.get("receipt").get("eventId").asText();
        var report=summary(b,f.w,"2024-02-01","2024-02-29",null);
        amount(report,"income","9000.00");amount(report,"consumption","0.00");amount(report,"reimbursementRecovery","1200.00");amount(report,"reimbursableCosts","1200.00");
        position(b,f.w,f.bank,"9000.00");
        assertThat(node(b.get(f.root+"/reimbursement-claims")).get("items").get(0).get("status").asText()).isEqualTo("RECOVERED");
        assertThat(b.write("PATCH",f.root+"/reimbursement-claims/"+id,Map.of("expectedAmount","1199","reason","Less"),null,"\"2\"").statusCode()).isEqualTo(409);
        assertThat(voided(b,transactions(f.w)+"/"+cost).statusCode()).isEqualTo(409);
        var changed=b.write("POST",f.root+"/receipts/"+event+"/allocations",Map.of("invoiceAllocations",List.of(allocation(invoice,"9000","1000")),"reimbursementAllocations",List.of(Map.of("claimId",id,"cashAmount","600")),"reason","Partial recovery"),UUID.randomUUID().toString(),tag(b,f.root+"/receipts/"+event));
        assertThat(changed.statusCode()).withFailMessage(changed.body()).isEqualTo(200);
        assertThat(node(changed).get("history").get(0).get("reimbursementAllocations")).hasSize(1);
        amount(summary(b,f.w,"2024-02-01","2024-02-29",null),"income","9600.00");position(b,f.w,f.bank,"9000.00");
        assertThat(node(b.get(f.root+"/reports/freelance?from=2024-02-01&to=2024-02-29&clientId="+f.client)).toString()).contains("9000.00","600.00");
    }
    @Test void businessClaimLimitsSerializeAndWaiverPreservesPaidCash()throws Exception{
        var f=business();var b=f.owner;
        String cost=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","1000","2024-02-10")));
        var body=Map.of("clientId",f.client,"costEventId",cost,"expectedAmount","700");
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            var a=pool.submit(()->b.post(f.root+"/reimbursement-claims",body));var z=pool.submit(()->b.post(f.root+"/reimbursement-claims",body));
            assertThat(List.of(a.get().statusCode(),z.get().statusCode())).containsExactlyInAnyOrder(201,409);
        }
        var c=node(b.get(f.root+"/reimbursement-claims")).get("items").get(0);
        String id=c.get("id").asText();
        assertThat(b.write("PATCH",f.root+"/reimbursement-claims/"+id,Map.of("waived",true,"reason","Client released"),null,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(node(b.get(f.root+"/reimbursement-claims?status=WAIVED")).get("items")).hasSize(1);
        position(b,f.w,f.bank,"-1000.00");
        var stranger=new Browser("other-business",true);
        assertThat(stranger.get(f.root+"/reimbursement-claims").statusCode()).isEqualTo(404);
        assertThat(stranger.get(f.root+"/tax-plans/2023").statusCode()).isEqualTo(404);
        assertThat(stranger.get(f.root+"/reports/freelance").statusCode()).isEqualTo(404);
    }
    @Test void businessEquipmentKeepsGrossAndBusinessCostSeparate()throws Exception{
        var f=business();var b=f.owner;
        String cost=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","1000","2024-02-10")));
        var input=Map.of("purchaseEventId",cost,"description","Laptop","acquisitionDate","2024-02-10","businessUsePercent","75");
        var e=save(b,f.root+"/equipment",input);String id=aid(e);
        assertThat(b.post(f.root+"/equipment",input).statusCode()).isEqualTo(409);
        amount(summary(b,f.w,"2024-02-01","2024-02-29",null),"capitalPurchases","1000.00");
        amount(summary(b,f.w,"2024-02-01","2024-02-29",null),"consumption","0.00");
        assertThat(b.write("PATCH",f.root+"/equipment/"+id,Map.of("businessUsePercent","50","disposedDate","2024-03-01","reason","Sold equipment"),null,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(node(b.get(f.root+"/equipment")).get("items")).isEmpty();
        assertThat(node(b.get(f.root+"/equipment?includeDisposed=true")).get("items")).hasSize(1);
        position(b,f.w,f.bank,"-1000.00");
        assertThat(node(b.get(f.root+"/reports/freelance?from=2024-02-01&to=2024-02-29")).toString()).contains("500.00","EQUIPMENT_SHARE");
    }
    @Autowired com.tracker.finance.modules.freelance.infrastructure.TaxDueNotices taxNotices;
    @Test void businessTaxWorksheetCountsOnlyDatedActualsAndSupportsMissingEstimate()throws Exception{
        var f=business();var b=f.owner;String plan=f.root+"/tax-plans/2023";
        assertThat(node(b.get(plan)).get("estimatedLiability").isNull()).isTrue();
        assertThat(node(b.get(plan)).get("remainingPlanningAmount").isNull()).isTrue();
        var date=save(b,plan+"/planned-payments",Map.of("dueDate","2024-03-01","amount","7000"));
        assertThat(taxNotices.emitDue()).isEqualTo(1);assertThat(taxNotices.emitDue()).isZero();
        assertThat(b.write("PUT",plan,Map.of("estimatedLiability","20000"),null,tag(b,plan)).statusCode()).isEqualTo(200);
        String invoice=aid(save(b,f.root+"/invoices",invoiceBody(f,"TDS","10000",false)));
        save(b,f.root+"/receipts",Map.of("invoiceAllocations",List.of(allocation(invoice,"0","5000"))));
        String key=UUID.randomUUID().toString();
        var input=Map.of("newPayment",Map.of("accountId",f.bank,"date","2024-03-01","amount","10000"));
        var payment=b.write("POST",plan+"/payments",input,key,null);
        assertThat(payment.statusCode()).withFailMessage(payment.body()).isEqualTo(201);
        assertThat(b.write("POST",plan+"/payments",input,key,null).statusCode()).isEqualTo(201);
        position(b,f.w,f.bank,"-10000.00");
        var worksheet=node(b.get(plan));assertThat(worksheet.get("remainingPlanningAmount").asText()).isEqualTo("5000.00");
        assertThat(worksheet.get("recordedWithholding").asText()).isEqualTo("5000.00");
        String id=node(payment).get("id").asText();
        assertThat(b.write("PATCH",plan+"/planned-payments/"+aid(date),Map.of("completedPaymentId",id),null,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(b.write("POST",plan+"/payments/"+id+"/unlink",Map.of("reason","Correct year"),UUID.randomUUID().toString(),"\"1\"").statusCode()).isEqualTo(200);
        worksheet=node(b.get(plan));assertThat(worksheet.get("recordedTaxPayments").asText()).isEqualTo("0.00");
        assertThat(worksheet.get("plannedPayments").get(0).get("completedPaymentId").isNull()).isTrue();
        position(b,f.w,f.bank,"-10000.00");
        assertThat(b.post(plan+"/payments",Map.of("newPayment",Map.of("accountId",f.bank,"date","2023-03-31","amount","1"))).statusCode()).isEqualTo(400);
        assertThat(node(b.get(f.root+"/tax-plans/2024")).get("recordedWithholding").asText()).isEqualTo("0.00");
        var p=summary(b,f.w,"2024-03-01","2024-03-31",null);amount(p,"consumption","0.00");amount(p,"taxPayments","10000.00");
    }


    @Test void businessClientCostsUseExplicitAttributionAndClaimsCanBeRestored()throws Exception{
        var f=business();var b=f.owner;
        String other=aid(save(b,f.root+"/clients",Map.of("name","Second studio")));
        String cost=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","1000","2024-02-10")));
        String claim=aid(save(b,f.root+"/reimbursement-claims",Map.of("clientId",f.client,"costEventId",cost,"expectedAmount","400")));
        save(b,f.root+"/reimbursement-claims",Map.of("clientId",other,"costEventId",cost,"expectedAmount","600"));
        var metrics=node(b.get(f.root+"/reports/freelance?from=2024-02-01&to=2024-02-29&clientId="+f.client)).get("metrics");
        for(var metric:metrics)if(metric.get("code").asText().equals("REIMBURSABLE_COST"))assertThat(metric.get("amount").asText()).isEqualTo("0.00");
        assertThat(b.get(f.root+"/reimbursement-claims?status=INVALID").statusCode()).isEqualTo(400);
        assertThat(b.get(f.root+"/reports/freelance?from=2024-03-01&to=2024-02-01").statusCode()).isEqualTo(400);
        assertThat(b.get(f.root+"/reports/freelance?from=2024-01-01&to=2025-01-01").statusCode()).isEqualTo(400);
        var first=node(b.get(f.root+"/reimbursement-claims?limit=1"));
        assertThat(first.get("items")).hasSize(1);
        assertThat(node(b.get(f.root+"/reimbursement-claims?limit=1&cursor="+URLEncoder.encode(first.get("nextCursor").asText(),java.nio.charset.StandardCharsets.UTF_8))).get("items")).hasSize(1);
        String classPath=transactions(f.w)+"/"+cost+"/business-classification";
        assertThat(patch(b,classPath,Map.of("nature","PERSONAL","businessUsePercent","0","taxReview","NOT_DEDUCTIBLE","reason","Wrong nature")).statusCode()).isEqualTo(409);
        assertThat(b.write("PATCH",f.root+"/reimbursement-claims/"+claim,Map.of("waived",true,"notes","Released","reason","Waive"),null,"\"1\"").statusCode()).isEqualTo(200);
        String alone=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","100","2024-02-11")));
        String standalone=aid(save(b,f.root+"/reimbursement-claims",Map.of("clientId",f.client,"costEventId",alone,"expectedAmount","100")));
        assertThat(b.write("PATCH",f.root+"/reimbursement-claims/"+standalone,Map.of("waived",true,"reason","Released"),null,"\"1\"").statusCode()).isEqualTo(200);
        String alonePath=transactions(f.w)+"/"+alone+"/business-classification";
        assertThat(patch(b,alonePath,Map.of("nature","PERSONAL","businessUsePercent","0","taxReview","NOT_DEDUCTIBLE","reason","Private")).statusCode()).isEqualTo(200);
        assertThat(b.write("PATCH",f.root+"/reimbursement-claims/"+standalone,Map.of("waived",false,"reason","Client agreed"),null,"\"2\"").statusCode()).isEqualTo(200);
        assertThat(node(b.get(alonePath)).get("nature").asText()).isEqualTo("REIMBURSABLE");
        var history=node(b.get(f.root+"/business-history/"+standalone+"?limit=1"));
        assertThat(history.get("items")).hasSize(1);assertThat(history.get("beforeVersion").asLong()).isEqualTo(3);
        assertThat(node(b.get(f.root+"/business-history/"+standalone+"?beforeVersion=3")).get("items")).hasSize(2);
        assertThatThrownBy(()->jdbc.update("update business_changes set reason='rewrite' where workspace_id=?",UUID.fromString(f.w)))
            .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    @Test void businessTaxAndEquipmentCorrectionsUsePreconditionsAndPreserveCash()throws Exception{
        var f=business();var b=f.owner;String plan=f.root+"/tax-plans/2023";
        var estimate=Map.of("estimatedLiability","0","notes","Estimated elsewhere");
        assertThat(b.write("PUT",plan,estimate,null,null).statusCode()).isEqualTo(428);
        assertThat(b.write("PUT",plan,estimate,null,"*").statusCode()).isEqualTo(200);
        assertThat(b.write("PUT",plan,estimate,null,"*").statusCode()).isEqualTo(412);
        String cost=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","100","2024-02-10")));
        var payment=save(b,plan+"/payments",Map.of("existingEventId",cost,"reference","Recorded payment"));
        assertThat(b.post(plan+"/payments",Map.of()).statusCode()).isEqualTo(400);
        assertThat(b.post(plan+"/payments",Map.of("existingEventId",cost)).statusCode()).isEqualTo(409);
        var date=save(b,plan+"/planned-payments",Map.of("dueDate","2024-03-01","amount","50"));
        String datePath=plan+"/planned-payments/"+aid(date);
        assertThat(b.write("PATCH",datePath,Map.of("completedPaymentId",aid(payment)),null,"\"1\"").statusCode()).isEqualTo(200);
        var cleared=new HashMap<String,Object>();cleared.put("completedPaymentId",null);cleared.put("notes","Reopened");
        var result=b.write("PATCH",datePath,cleared,null,"\"2\"");
        assertThat(result.statusCode()).withFailMessage(result.body()).isEqualTo(200);
        assertThat(node(result).get("completedPaymentId").isNull()).isTrue();
        assertThat(b.write("DELETE",datePath,null,null,"\"1\"").statusCode()).isEqualTo(412);
        assertThat(b.write("DELETE",datePath,null,null,"\"3\"").statusCode()).isEqualTo(204);
        assertThat(node(b.get(plan)).get("plannedPayments")).isEmpty();
        assertThat(b.get(f.root+"/tax-plans/1999").statusCode()).isEqualTo(400);
        String purchase=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","500","2024-02-10")));
        String equipment=aid(save(b,f.root+"/equipment",Map.of("purchaseEventId",purchase,"description","Computer","acquisitionDate","2024-02-10","businessUsePercent","100")));
        String path=f.root+"/equipment/"+equipment;
        assertThat(b.write("PATCH",path,Map.of("disposedDate","2024-02-01","reason","Too early"),null,"\"1\"").statusCode()).isEqualTo(400);
        assertThat(b.write("PATCH",path,Map.of("disposedDate","2024-02-20","reason","Disposed"),null,"\"1\"").statusCode()).isEqualTo(200);
        var restore=new HashMap<String,Object>();restore.put("disposedDate",null);restore.put("reason","Correct entry");
        assertThat(b.write("PATCH",path,restore,null,"\"2\"").statusCode()).isEqualTo(200);
        assertThat(node(b.get(f.root+"/equipment")).get("items")).hasSize(1);
        position(b,f.w,f.bank,"-600.00");
    }
    @Test void businessClassificationsUpdateBudgetConsumptionAndClientRefunds()throws Exception{
        var f=business();var b=f.owner;var category=category(b,f.w,"EXPENSE");
        save(b,f.root+"/budgets",Map.of("categoryId",category,"month","2024-02","limit","200"));
        String event=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","100.05","2024-02-10")));
        String path=transactions(f.w)+"/"+event+"/business-classification";
        var classification=Map.of("nature","OPERATING","businessUsePercent","50","taxReview","POTENTIAL","clientId",f.client,"reason","Mixed use");
        assertThat(patch(b,path,classification).statusCode()).isEqualTo(200);
        save(b,transactions(f.w)+"/"+event+"/refunds",Map.of("amount","0.01","date","2024-03-10","reason","First refund"));
        save(b,transactions(f.w)+"/"+event+"/refunds",Map.of("amount","0.01","date","2024-02-15","reason","Backdated refund"));
        assertThat(node(b.get(f.root+"/budgets?month=2024-02")).toString()).contains("50.02");
        amount(summary(b,f.w,"2024-03-01","2024-03-31",null),"consumption","0.00");
        assertThat(node(b.get(transactions(f.w)+"?from=2024-02-01&to=2024-03-31&clientId="+f.client)).get("items")).hasSize(3);
        assertThat(node(b.get(f.root+"/reports/freelance?from=2024-02-01&to=2024-03-31&clientId="+f.client)).toString()).contains("50.02");
    }

    @Test void businessConcurrentRecoveriesCannotOverallocateClaimAndWaivedHistoryRemainsCorrectable()throws Exception{
        var f=business();var b=f.owner;
        String cost=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","100","2024-02-10")));
        String claim=aid(save(b,f.root+"/reimbursement-claims",Map.of("clientId",f.client,"costEventId",cost,"expectedAmount","100")));
        var body=Map.of("newReceipt",Map.of("accountId",f.bank,"date","2024-02-15","title","Recovery","cashAmount","80"),
            "invoiceAllocations",List.of(),"reimbursementAllocations",List.of(Map.of("claimId",claim,"cashAmount","80")));
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            var one=pool.submit(()->b.post(f.root+"/receipts",body));var two=pool.submit(()->b.post(f.root+"/receipts",body));
            assertThat(List.of(one.get().statusCode(),two.get().statusCode())).containsExactlyInAnyOrder(201,409);
        }
        position(b,f.w,f.bank,"-20.00");
        var receipt=node(b.get(f.root+"/receipts")).get("items").get(0);
        String event=receipt.get("eventId").asText(),path=f.root+"/receipts/"+event;
        assertThat(b.write("PATCH",f.root+"/reimbursement-claims/"+claim,Map.of("waived",true,"reason","Waive remainder"),null,"\"2\"").statusCode()).isEqualTo(200);
        var increase=Map.of("invoiceAllocations",List.of(),"reimbursementAllocations",List.of(Map.of("claimId",claim,"cashAmount","81")),"reason","Wrong increase");
        assertThat(b.write("POST",path+"/allocations",increase,UUID.randomUUID().toString(),tag(b,path)).statusCode()).isEqualTo(409);
        var correction=Map.of("invoiceAllocations",List.of(),"reimbursementAllocations",List.of(Map.of("claimId",claim,"cashAmount","40")),"reason","Correct prior allocation");
        var revised=b.write("POST",path+"/allocations",correction,UUID.randomUUID().toString(),tag(b,path));
        assertThat(revised.statusCode()).withFailMessage(revised.body()).isEqualTo(200);
        assertThat(node(revised).get("history")).hasSize(2);
        assertThat(node(b.get(f.root+"/reimbursement-claims")).get("items").get(0).get("recovered").asText()).isEqualTo("40.00");
        position(b,f.w,f.bank,"-20.00");
    }
    @Test void freelanceOneReceiptNeverDuplicatesCashOrCountsWithholdingAsIncome()throws Exception{
        var f=business();var b=f.owner;
        String invoice=aid(save(b,f.root+"/invoices",invoiceBody(f,"INV-001","10000",false)));
        String path=f.root+"/receipts",key=UUID.randomUUID().toString();
        var input=Map.of("newReceipt",Map.of("accountId",f.bank,"title","Client payment","date","2024-02-15","cashAmount","9000"),
            "invoiceAllocations",List.of(allocation(invoice,"9000","1000")));
        for(int n=0;n<2;n++){var response=b.write("POST",path,input,key,null);assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(201);}
        position(b,f.w,f.bank,"9000.00");
        var saved=node(b.get(f.root+"/invoices/"+invoice)).get("invoice");
        assertThat(saved.get("outstanding").asText()).isEqualTo("0.00");assertThat(saved.get("status").asText()).isEqualTo("PAID");
        var report=summary(b,f.w,"2024-02-01","2024-02-29",null);
        amount(report,"income","9000.00");assertThat(report.get("outstanding").toString()).contains("1000.00","INVOICE_RECEIVABLES");
        var receipt=node(b.get(path)).get("items").get(0);String event=receipt.get("eventId").asText();
        assertThat(voided(b,transactions(f.w)+"/"+event).statusCode()).isEqualTo(409);
        assertThat(node(b.get(transactions(f.w)+"?from=2024-02-01&to=2024-02-29&clientId="+f.client)).get("items")).hasSize(1);
        var revised=b.write("POST",path+"/"+event+"/allocations",Map.of("invoiceAllocations",List.of(allocation(invoice,"4000","500")),"reason","Allocation correction"),UUID.randomUUID().toString(),"\"1\"");
        assertThat(revised.statusCode()).withFailMessage(revised.body()).isEqualTo(200);
        assertThat(node(revised).get("receipt").get("advance").asText()).isEqualTo("5000.00");
        assertThat(node(revised).get("history")).hasSize(2);
        saved=node(b.get(f.root+"/invoices/"+invoice)).get("invoice");
        assertThat(saved.get("status").asText()).isEqualTo("PART_PAID");assertThat(saved.get("outstanding").asText()).isEqualTo("5500.00");
        position(b,f.w,f.bank,"9000.00");
    }
    @Test void freelanceExistingAndNoncashReceiptsRespectAllocationAndPrivacyBoundaries()throws Exception{
        var f=business();var b=f.owner;
        String first=aid(save(b,f.root+"/invoices",invoiceBody(f,"A","1000",false)));
        String second=aid(save(b,f.root+"/invoices",invoiceBody(f,"B","2000",false)));
        String existing=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"INCOME","1200","2024-02-10")));
        var body=Map.of("existingEventId",existing,"invoiceAllocations",List.of(allocation(first,"600","0"),allocation(second,"400","0")));
        var receipt=save(b,f.root+"/receipts",body).get("receipt");
        assertThat(receipt.get("eventId").asText()).isEqualTo(existing);assertThat(receipt.get("advance").asText()).isEqualTo("200.00");
        assertThat(b.post(f.root+"/receipts",body).statusCode()).isEqualTo(409);
        assertThat(patch(b,transactions(f.w)+"/"+existing,Map.of("amount","10","reason","Replace")).statusCode()).isEqualTo(409);
        var noncash=save(b,f.root+"/receipts",Map.of("invoiceAllocations",List.of(allocation(second,"0","500")))).get("receipt");
        assertThat(noncash.get("cashAmount").asText()).isEqualTo("0.00");position(b,f.w,f.bank,"1200.00");
        assertThat(node(b.get(f.root+"/invoices/"+second)).get("invoice").get("outstanding").asText()).isEqualTo("1100.00");
        var wrong=new Browser("otherfreelancer",true);String other="/workspaces/"+create(wrong,"FREELANCE");
        for(String path:List.of(f.root+"/clients",f.root+"/receipts/"+existing,other+"/invoices/"+first))assertThat(wrong.get(path).statusCode()).isEqualTo(404);
        var invalid=allocation(first,"0","1");invalid.put("withholdingDate","2999-01-01");
        assertThat(b.post(f.root+"/receipts",Map.of("invoiceAllocations",List.of(invalid))).statusCode()).isEqualTo(400);
        String url=f.root+"/receipts/"+existing+"/allocations";String key=UUID.randomUUID().toString();
        assertThat(b.write("POST",url,Map.of("invoiceAllocations",List.of(allocation(second,"1201","0")),"reason","Over cash"),key,"\"1\"").statusCode()).isEqualTo(409);
        var detach=Map.of("invoiceAllocations",List.of(),"reason","Undo allocations");
        assertThat(b.write("POST",url,detach,key,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(b.write("POST",url,detach,UUID.randomUUID().toString(),"\"1\"").statusCode()).isEqualTo(412);
        assertThat(voided(b,transactions(f.w)+"/"+existing).statusCode()).isEqualTo(200);
        position(b,f.w,f.bank,"0.00");
    }
    @Test void freelanceDraftReferenceAdjustmentsAndConcurrentSettlement()throws Exception{
        var f=business();var b=f.owner;String root=f.root+"/invoices";
        var draft=save(b,root,invoiceBody(f,"Ref-1","1000",true));String id=aid(draft),path=root+"/"+id;
        assertThat(b.post(root,invoiceBody(f,"ref-1","500",false)).statusCode()).isEqualTo(409);
        var noncash=Map.of("invoiceAllocations",List.of(allocation(id,"0","800")));
        assertThat(b.post(f.root+"/receipts",noncash).statusCode()).isEqualTo(409);
        assertThat(patch(b,path,Map.of("draft",false,"reason","Issued")).statusCode()).isEqualTo(200);
        assertThat(node(b.get(root+"?overdue=true")).get("items")).hasSize(1);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            var a=pool.submit(()->b.post(f.root+"/receipts",noncash));
            var c=pool.submit(()->b.post(f.root+"/receipts",noncash));
            assertThat(List.of(a.get().statusCode(),c.get().statusCode())).containsExactlyInAnyOrder(201,409);
        }
        var adjustment=Map.of("amount","-201","date","2024-03-01","reason","Credit");
        assertThat(b.write("POST",path+"/adjustments",adjustment,UUID.randomUUID().toString(),tag(b,path)).statusCode()).isEqualTo(409);
        assertThat(b.write("POST",path+"/adjustments",Map.of("amount","-200","date","2024-03-01","reason","Credit"),UUID.randomUUID().toString(),tag(b,path)).statusCode()).isEqualTo(200);
        assertThat(voided(b,path).statusCode()).isEqualTo(409);
        assertThat(b.write("PATCH",f.root+"/clients/"+f.client,Map.of("archived",true),null,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(b.post(root,invoiceBody(f,"New","100",false)).statusCode()).isEqualTo(409);
        assertThat(node(b.get(f.root+"/clients")).get("items")).isEmpty();
        assertThat(node(b.get(f.root+"/clients?includeArchived=true")).get("items")).hasSize(1);
        assertThat(node(b.get(path+"?limit=1")).get("beforeChange").isNumber()).isTrue();
    }

    @Test void freelanceListsEditsAndRetentionPreserveThePrivateBoundary()throws Exception{
        var f=business();var b=f.owner;String root=f.root;
        var second=save(b,root+"/clients",Map.of("name","100% Art"));
        assertThat(node(b.get(root+"/clients?q=%25")).get("items")).hasSize(1);
        var first=node(b.get(root+"/clients?limit=1"));
        assertThat(node(b.get(root+"/clients?limit=1&cursor="+first.get("nextCursor").asText())).get("items")).hasSize(1);
        assertThat(b.get(root+"/clients?q=other&cursor="+first.get("nextCursor").asText()).statusCode()).isEqualTo(400);
        var fields=new HashMap<String,Object>();fields.put("email",null);fields.put("notes","Private note");fields.put("name","Renamed studio");
        var client=b.write("PATCH",root+"/clients/"+f.client,fields,null,"\"1\"");
        assertThat(client.statusCode()).withFailMessage(client.body()).isEqualTo(200);assertThat(node(client).get("email").isNull()).isTrue();
        assertThat(b.write("PATCH",root+"/clients/"+f.client,Map.of(),null,"\"2\"").statusCode()).isEqualTo(400);
        String invoice=aid(save(b,root+"/invoices",invoiceBody(f,"Test-1","200",false)));
        String draft=aid(save(b,root+"/invoices",invoiceBody(f,"Test-2","300",true)));
        String list=root+"/invoices?clientId="+f.client+"&from=2024-01-01&to=2024-03-31&status=DRAFT";
        assertThat(node(b.get(list)).get("items").get(0).get("id").asText()).isEqualTo(draft);
        var pg=node(b.get(root+"/invoices?limit=1"));
        assertThat(node(b.get(root+"/invoices?limit=1&cursor="+pg.get("nextCursor").asText())).get("items")).hasSize(1);
        assertThat(b.get(root+"/invoices?from=2024-03-01&to=2024-02-01").statusCode()).isEqualTo(400);
        String inv=root+"/invoices/"+invoice;
        assertThat(patch(b,inv,Map.of("draft",true,"reason","Roll back")).statusCode()).isEqualTo(409);
        assertThat(patch(b,inv,Map.of("reference","Changed","dueDate","2024-04-01","notes","Revised terms","reason","Client confirmed")).statusCode()).isEqualTo(200);
        assertThat(voided(b,root+"/invoices/"+draft).statusCode()).isEqualTo(200);
        var receipt=save(b,root+"/receipts",Map.of("invoiceAllocations",List.of(allocation(invoice,"0","10"))));
        String event=receipt.get("receipt").get("eventId").asText(),r=root+"/receipts/"+event;
        var replacement=Map.of("invoiceAllocations",List.of(allocation(invoice,"0","15")),"reason","Updated reference");
        assertThat(b.write("POST",r+"/allocations",replacement,UUID.randomUUID().toString(),tag(b,r)).statusCode()).isEqualTo(200);
        assertThat(node(b.get(r+"?limit=1")).get("beforeRevision").asLong()).isEqualTo(2);
        assertThat(node(b.get(r+"?beforeRevision=2")).get("history").get(0).get("version").asLong()).isEqualTo(1);
        assertThatThrownBy(()->jdbc.update("update receipt_invoice_allocations set cash=1 where event_id=?",UUID.fromString(event)))
            .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        var personal="/workspaces/"+create(b,"PERSONAL");assertThat(b.get(personal+"/clients").statusCode()).isEqualTo(404);
        var survivor=new Browser("survivor",true);String other="/workspaces/"+create(survivor,"FREELANCE");
        save(survivor,other+"/clients",Map.of("name","Keep"));
        assertThatThrownBy(()->freelanceRetention.purgePrivateData(b.actor,2)).isInstanceOf(IllegalStateException.class);
        assertThat(freelanceRetention.expireBefore(Instant.now(),2)).isZero();
        String cost=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","100","2024-02-10")));
        String claim=aid(save(b,root+"/reimbursement-claims",Map.of("clientId",f.client,"costEventId",cost,"expectedAmount","100")));
        save(b,root+"/receipts",Map.of("newReceipt",Map.of("accountId",f.bank,"date","2024-02-15","cashAmount","50","title","Reimbursement"),"invoiceAllocations",List.of(),"reimbursementAllocations",List.of(Map.of("claimId",claim,"cashAmount","50"))));
        String purchase=aid(save(b,transactions(f.w),movement(b,f.w,f.bank,"EXPENSE","200","2024-02-10")));
        save(b,root+"/equipment",Map.of("purchaseEventId",purchase,"description","Desk","acquisitionDate","2024-02-10","businessUsePercent","100"));
        save(b,root+"/tax-plans/2023/payments",Map.of("newPayment",Map.of("accountId",f.bank,"date","2024-03-01","amount","10")));
        save(b,root+"/tax-plans/2023/planned-payments",Map.of("dueDate","2024-03-15","amount","10"));
        jdbc.update("update identity_users set status='DELETING' where id=?",b.actor);
        int batches=0;
        while(!freelanceRetention.purgePrivateData(b.actor,2)){assertThat(++batches).isLessThan(30);}
        assertThat(jdbc.queryForObject("select count(*) from freelance_clients where workspace_id=?",Integer.class,UUID.fromString(f.w))).isZero();
        assertThat(node(survivor.get(other+"/clients")).get("items")).hasSize(1);
    }
    @Test void freelanceInvalidAllocationsLeaveNoCashOrReceiptBehind()throws Exception{
        var f=business();var b=f.owner;String invoice=aid(save(b,f.root+"/invoices",invoiceBody(f,"A","100",false)));
        var source=Map.of("accountId",f.bank,"title","Payment","date","2024-02-15","cashAmount","150");
        var ref=allocation(invoice,"1","0");ref.put("reference","No withholding");
        for(var rows:List.of(List.of(allocation(invoice,"0","0")),List.of(ref),List.of(allocation(invoice,"1","0"),allocation(invoice,"2","0")))){
            assertThat(b.post(f.root+"/receipts",Map.of("newReceipt",source,"invoiceAllocations",rows)).statusCode()).isEqualTo(400);
        }
        assertThat(b.post(f.root+"/receipts",Map.of("invoiceAllocations",List.of())).statusCode()).isEqualTo(400);
        assertThat(b.post(f.root+"/receipts",Map.of("newReceipt",source,"invoiceAllocations",List.of(allocation(invoice,"101","0")))).statusCode()).isEqualTo(409);
        assertThat(b.post(f.root+"/receipts",Map.of("newReceipt",source,"invoiceAllocations",List.of(),"reimbursementAllocations",List.of(Map.of("claimId",UUID.randomUUID(),"cashAmount","1")))).statusCode()).isEqualTo(404);
        assertThat(b.post(f.root+"/receipts",Map.of("existingEventId",UUID.randomUUID(),"newReceipt",source,"invoiceAllocations",List.of())).statusCode()).isEqualTo(400);
        position(b,f.w,f.bank,"0.00");assertThat(node(b.get(f.root+"/receipts")).get("items")).isEmpty();
        var receipt=save(b,f.root+"/receipts",Map.of("newReceipt",source,"invoiceAllocations",List.of()));
        assertThat(receipt.get("receipt").get("advance").asText()).isEqualTo("150.00");
        String id=receipt.get("receipt").get("eventId").asText(),url=f.root+"/receipts/"+id;
        assertThat(voided(b,transactions(f.w)+"/"+id).statusCode()).isEqualTo(200);
        assertThat(node(b.get(url)).get("receipt").get("status").asText()).isEqualTo("VOIDED");
        assertThat(b.write("POST",url+"/allocations",Map.of("invoiceAllocations",List.of(),"reason","Closed"),UUID.randomUUID().toString(),tag(b,url)).statusCode()).isEqualTo(409);
    }

    @Test void exactSummaryAndAllMetricDrilldownsReconcile()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","5000","2024-01-01"));
        save(b,transactions(w),movement(b,w,a,"INCOME","20000","2024-02-01"));save(b,transactions(w),movement(b,w,a,"EXPENSE","750.25","2024-02-02"));
        var report=summary(b,w,"2024-01-01","2024-02-29",null);
        amount(report,"income","20000.00");amount(report,"consumption","750.25");amount(report,"periodSurplus","19249.75");amount(report,"cashInflow","20000.00");amount(report,"cashOutflow","750.25");amount(report,"netCashChange","24249.75");amount(report,"openingMovements","5000.00");
        assertThat(report.get("closingPosition").asText()).isEqualTo("24249.75");assertThat(report.get("startingPosition").asText()).isEqualTo("0.00");
        for(String key:List.of("income","consumption","periodSurplus","cashInflow","cashOutflow","netCashChange","openingMovements","adjustments","transfers"))reconcileDrill(b,report.get(key));
        assertThat(report.get("expected").get("status").asText()).isEqualTo("AVAILABLE");assertThat(report.get("outstanding").get("status").asText()).isEqualTo("AVAILABLE");
        for(String key:List.of("capitalPurchases","taxPayments","reimbursementRecovery","reimbursableCosts")){assertThat(report.get(key).get("available").asBoolean()).isFalse();assertThat(report.get(key).get("amount").isNull()).isTrue();}
        var month=summary(b,w,"2024-02-01","2024-02-29",a);assertThat(month.get("startingPosition").asText()).isEqualTo("5000.00");amount(month,"netCashChange","19249.75");assertThat(month.get("householdConsumption").get("status").asText()).isEqualTo("EXCLUDED_BY_ACCOUNT_FILTER");
    }
    @Test void movedCorrectionsNeverLeakOldAccountsCategoriesOrCashSigns()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Old account","BANK","0","2024-01-01")),c=aid(account(b,w,"New account","BANK","0","2024-01-01"));
        UUID oldCategory=category(b,w,"EXPENSE");
        var newCategory=save(b,categories(w),Map.of("name","New category","applicableTo","EXPENSE"));
        var original=new HashMap<>(movement(b,w,a,"EXPENSE","100","2024-02-01"));original.put("categoryId",oldCategory);
        var e=save(b,transactions(w),original);String path=transactions(w)+"/"+aid(e);
        var r=patch(b,path,Map.of("amount","120","accountId",c,"categoryId",aid(newCategory),"date","2024-03-01","reason","Move corrected receipt"));assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(200);
        amount(summary(b,w,"2024-02-01","2024-02-29",null),"cashInflow","0.00");amount(summary(b,w,"2024-02-01","2024-02-29",null),"cashOutflow","0.00");
        amount(summary(b,w,"2024-03-01","2024-03-31",a),"consumption","0.00");var newReport=summary(b,w,"2024-03-01","2024-03-31",c);amount(newReport,"consumption","120.00");reconcileDrill(b,newReport.get("consumption"));
        assertThat(node(b.get(transactions(w)+"?from=2024-03-01&to=2024-03-31&accountId="+a)).get("items").size()).isZero();
        assertThat(node(b.get(transactions(w)+"?from=2024-03-01&to=2024-03-31&categoryId="+oldCategory)).get("items").size()).isZero();
        assertThat(patch(b,path,Map.of("type","INCOME","categoryId",category(b,w,"INCOME"),"reason","Reclassify receipt")).statusCode()).isEqualTo(200);
        var reclassified=summary(b,w,"2024-03-01","2024-03-31",c);amount(reclassified,"income","120.00");amount(reclassified,"consumption","0.00");amount(reclassified,"cashInflow","120.00");amount(reclassified,"cashOutflow","0.00");
        assertThat(voided(b,path).statusCode()).isEqualTo(200);var empty=summary(b,w,"2024-01-01","2024-03-31",null);amount(empty,"income","0.00");amount(empty,"cashInflow","0.00");amount(empty,"cashOutflow","0.00");
    }
    @Test void actualDateRefundsAreNegativeSpendingAndCategoryNamesStayCurrent()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));
        var cat=save(b,categories(w),Map.of("name","Clothes","applicableTo","EXPENSE"));var body=new HashMap<>(movement(b,w,a,"EXPENSE","1000","2024-10-02"));body.put("categoryId",aid(cat));var e=save(b,transactions(w),body);
        save(b,transactions(w)+"/"+aid(e)+"/refunds",Map.of("amount","250","date","2024-11-02","reason","Return"));
        assertThat(b.write("PATCH",categories(w)+"/"+aid(cat),Map.of("name","Clothing","archived",true),null,"\"1\"").statusCode()).isEqualTo(200);
        amount(summary(b,w,"2024-10-01","2024-10-31",null),"consumption","1000.00");var november=summary(b,w,"2024-11-01","2024-11-30",null);amount(november,"consumption","-250.00");amount(november,"periodSurplus","250.00");amount(november,"income","0.00");amount(november,"cashInflow","250.00");reconcileDrill(b,november.get("consumption"));
        var rows=node(b.get(reports(w)+"/categories?from=2024-11-01&to=2024-11-30")).get("items");assertThat(rows.size()).isEqualTo(1);assertThat(rows.get(0).get("name").asText()).isEqualTo("Clothing");assertThat(rows.get(0).get("archived").asBoolean()).isTrue();reconcileDrill(b,rows.get(0).get("consumption"));
        var trends=node(b.get(reports(w)+"/trends?from=2024-11-01&to=2024-11-03&bucket=DAY")).get("items");assertThat(trends.size()).isEqualTo(3);amount(trends.get(0),"consumption","0.00");amount(trends.get(1),"consumption","-250.00");amount(trends.get(2),"consumption","0.00");reconcileDrill(b,trends.get(1).get("consumption"));
    }
    @Test void creditCardAndOwnedTransfersSeparateCashFromSpending()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),f=create(b,"FREELANCE"),a=aid(account(b,w,"Bank","BANK","5000","2024-01-01")),c=aid(account(b,w,"Card","CREDIT_CARD","0","2024-01-01")),business=aid(account(b,f,"Business","BANK","0","2024-01-01"));
        save(b,transactions(w),movement(b,w,c,"EXPENSE","1000","2024-02-01"));save(b,"/workspaces/"+w+"/transfers",Map.of("fromAccountId",a,"toAccountId",c,"amount","1000","date","2024-02-02"));
        save(b,"/owned-area-transfers",Map.of("fromWorkspaceId",w,"fromAccountId",a,"toWorkspaceId",f,"toAccountId",business,"amount","100","date","2024-02-03"));
        var area=summary(b,w,"2024-02-01","2024-02-29",null);amount(area,"cashOutflow","1000.00");amount(area,"consumption","1000.00");amount(area,"cashInflow","0.00");amount(area,"netCashChange","-1100.00");amount(area,"transfers","-100.00");reconcileDrill(b,area.get("transfers"));reconcileDrill(b,area.get("netCashChange"));
        var card=summary(b,w,"2024-02-01","2024-02-29",c);amount(card,"cashInflow","1000.00");amount(card,"cashOutflow","1000.00");assertThat(card.get("accountPositions").get(0).get("owedAmount").asText()).isEqualTo("0.00");
        amount(summary(b,f,"2024-02-01","2024-02-29",null),"income","0.00");amount(summary(b,f,"2024-02-01","2024-02-29",business),"cashInflow","100.00");
        for(String metric:List.of("cashInflow","cashOutflow","netCashChange"))reconcileDrill(b,card.get(metric));
    }
    @Test void openingsAndReconciliationExplainPositionsWithoutInflatingIncome()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Card","CREDIT_CARD","-50","2024-01-01")),path=accounts(w)+"/"+a;
        assertThat(b.write("POST",path+"/opening-correction",Map.of("openingDate","2024-01-01","openingBalance","-100","reason","Correct opening"),UUID.randomUUID().toString(),tag(b,path)).statusCode()).isEqualTo(200);
        assertThat(b.write("POST",path+"/reconciliations",Map.of("statementDate","2024-01-03","statementBalance","50","reason","Statement"),UUID.randomUUID().toString(),tag(b,path)).statusCode()).isEqualTo(201);
        var area=summary(b,w,"2024-01-01","2024-01-31",null);amount(area,"income","0.00");amount(area,"cashInflow","0.00");amount(area,"cashOutflow","0.00");amount(area,"openingMovements","-100.00");amount(area,"adjustments","150.00");amount(area,"netCashChange","50.00");
        var individual=summary(b,w,"2024-01-01","2024-01-31",a);amount(individual,"cashInflow","150.00");amount(individual,"cashOutflow","100.00");for(String key:List.of("cashInflow","cashOutflow","openingMovements","adjustments"))reconcileDrill(b,individual.get(key));
    }
    @Test void emptyBucketsDateBoundariesAndTimezoneDefaultsAreExplicit()throws Exception{
        NOW.set(Instant.parse("2026-11-01T00:30:00Z"));var b=new Browser("owner",true);String w=create(b,"PERSONAL");
        assertThat(b.write("PATCH","/workspaces/"+w,Map.of("timezone","America/Los_Angeles"),null,etag(b,w)).statusCode()).isEqualTo(200);
        var defaultScope=node(b.get(reports(w)+"/summary")).get("scope");assertThat(defaultScope.get("from").asText()).isEqualTo("2026-10-01");assertThat(defaultScope.get("to").asText()).isEqualTo("2026-10-31");
        var overview=node(b.get("/reports/overview"));assertThat(overview.get("from").asText()).isEqualTo("2026-11-01");assertThat(overview.get("areas").size()).isEqualTo(1);
        var days=node(b.get(reports(w)+"/trends?from=2024-02-28&to=2024-03-01&bucket=DAY")).get("items");assertThat(days.size()).isEqualTo(3);assertThat(days.get(1).get("start").asText()).isEqualTo("2024-02-29");
        var months=node(b.get(reports(w)+"/trends?from=2024-01-31&to=2024-03-01")).get("items");assertThat(months.size()).isEqualTo(3);assertThat(months.get(0).get("from").asText()).isEqualTo("2024-01-31");assertThat(months.get(2).get("to").asText()).isEqualTo("2024-03-01");
        assertThat(b.get(reports(w)+"/summary?from=2024-01-01&to=2024-12-31").statusCode()).isEqualTo(200);
        for(String query:List.of("from=2024-01-01&to=2025-01-01","from=2024-03-01&to=2024-02-01","from=2024-02-30","to=2024-1-1"))assertThat(b.get(reports(w)+"/summary?"+query).statusCode()).isEqualTo(400);
        assertThat(b.get(reports(w)+"/trends?bucket=YEAR").statusCode()).isEqualTo(400);assertThat(b.get("/reports/overview?from=2024-03-01&to=2024-01-01").statusCode()).isEqualTo(400);
    }
    @Test void overviewNeverCombinesOrLeaksPrivateAreasAndMembershipIsRechecked()throws Exception{
        var owner=new Browser("owner",true);var member=new Browser("member",true);var unverified=new Browser("unverified",false);
        String p=create(owner,"PERSONAL"),h=create(owner,"HOUSEHOLD"),own=create(member,"PERSONAL");join(owner,h,member);
        String privateAccount=aid(account(owner,p,"Private bank","BANK","123","2024-01-01")),shared=aid(account(owner,h,"Joint","BANK","45","2024-01-01"));
        save(owner,transactions(h),movement(owner,h,shared,"INCOME","50","2024-02-01"));
        var overview=node(member.get("/reports/overview?from=2024-02-01&to=2024-02-29"));assertThat(overview.get("areas").size()).isEqualTo(2);assertThat(overview.toString()).doesNotContain(p,privateAccount,"Private bank","grandTotal");
        amount(summary(member,h,"2024-02-01","2024-02-29",null),"income","50.00");
        for(String operation:List.of("summary","categories","trends")){assertThat(member.get(reports(p)+"/"+operation).statusCode()).isEqualTo(404);assertThat(member.get(reports(h)+"/"+operation+"?accountId="+privateAccount).statusCode()).isEqualTo(404);assertThat(unverified.get(reports(h)+"/"+operation).statusCode()).isEqualTo(403);}
        assertThat(unverified.get("/reports/overview").statusCode()).isEqualTo(403);
        jdbc.update("update memberships set status='REMOVED',ended_at=now() where workspace_id=? and user_id=?",UUID.fromString(h),member.actor);
        assertThat(member.get(reports(h)+"/summary").statusCode()).isEqualTo(404);assertThat(node(member.get("/reports/overview")).get("areas").size()).isEqualTo(1);
        assertThat(node(member.get("/reports/overview")).get("areas").get(0).get("scope").get("workspaceId").asText()).isEqualTo(own);
    }
    @Test void reportCursorBindsMeasureAndPaginationMatchesAggregates()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));
        for(int i=0;i<3;i++)save(b,transactions(w),movement(b,w,a,"EXPENSE","0.10","2024-02-01"));
        var report=summary(b,w,"2024-02-01","2024-02-29",null);amount(report,"consumption","0.30");String path=drill(report.get("consumption").get("drillDown"));
        var first=node(b.get(path+"&limit=1"));String cursor=URLEncoder.encode(first.get("nextCursor").asText(),java.nio.charset.StandardCharsets.UTF_8);
        assertThat(node(b.get(path+"&limit=1&cursor="+cursor)).get("items").size()).isEqualTo(1);
        assertThat(b.get(path.replace("CONSUMPTION","INCOME")+"&limit=1&cursor="+cursor).statusCode()).isEqualTo(400);
        assertThat(b.get(transactions(w)+"?reportMeasure=BAD").statusCode()).isEqualTo(400);reconcileDrill(b,report.get("consumption"));
    }
    @Test void v7UpgradeAttributesOriginalAndReversalAccountsExactly()throws Exception{
        jdbc.execute("create database report_upgrade");
        String url=DATABASE.getJdbcUrl().replace("/report_tests","/report_upgrade");
        var migration=org.flywaydb.core.Flyway.configure().dataSource(url,DATABASE.getUsername(),DATABASE.getPassword()).locations("classpath:db/migration").target("7").load();migration.migrate();
        var db=new JdbcTemplate(new org.springframework.jdbc.datasource.DriverManagerDataSource(url,DATABASE.getUsername(),DATABASE.getPassword()));
        UUID actor=UUID.randomUUID(),w=UUID.randomUUID(),a=UUID.randomUUID(),b=UUID.randomUUID(),event=UUID.randomUUID(),r1=UUID.randomUUID(),r2=UUID.randomUUID(),p1=UUID.randomUUID(),f1=UUID.randomUUID();
        var tx=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.support.JdbcTransactionManager(db.getDataSource()));
        tx.executeWithoutResult(status->{
            db.update("insert into identity_users(id,normalized_email,normalized_username,display_name,password_hash,adult_attested_at,status) values (?,'upgrade@example.invalid','upgrade','Synthetic','unused',now(),'ACTIVE')",actor);
            db.update("insert into workspaces(id,kind,owner_user_id,name,timezone) values (?,'PERSONAL',?,'Upgrade','UTC')",w,actor);
            db.update("insert into memberships(workspace_id,user_id,role) values (?,?,'OWNER')",w,actor);
            for(UUID account:List.of(a,b))db.update("insert into accounts(id,workspace_id,name,normalized_name,type,opening_date,created_by) values (?,?,?,?,'BANK','2024-01-01',?)",account,w,account.toString(),account.toString(),actor);
            UUID category=db.queryForObject("select id from categories where workspace_id=? and applicable_type='EXPENSE'",UUID.class,w);
            db.update("insert into financial_events(id,workspace_id,kind,creator_user_id,source,command_id,operation_group_id) values (?,?,'EXPENSE',?,'MANUAL',?,?)",event,w,actor,UUID.randomUUID(),event);
            db.update("insert into event_revisions(id,workspace_id,event_id,revision_no,effective_date,title,amount,actor_user_id,kind) values (?,?,?,1,'2024-01-01','Original',100,?,'EXPENSE'),(?,?,?,2,'2024-02-01','Corrected',120,?,'EXPENSE')",r1,w,event,actor,r2,w,event,actor);
            db.update("update financial_events set current_revision_id=?,version=2 where id=?",r2,event);
            db.update("insert into account_postings(id,workspace_id,account_id,event_id,revision_id,signed_amount,effective_date) values (?,?,?,?,?,-100,'2024-01-01')",p1,w,a,event,r1);
            db.update("insert into account_postings(id,workspace_id,account_id,event_id,revision_id,signed_amount,effective_date,reversal_of) values (?,?,?,?,?,100,'2024-01-01',?)",UUID.randomUUID(),w,a,event,r2,p1);
            db.update("insert into account_postings(id,workspace_id,account_id,event_id,revision_id,signed_amount,effective_date) values (?,?,?,?,?,-120,'2024-02-01')",UUID.randomUUID(),w,b,event,r2);
            db.update("insert into report_effects(id,workspace_id,event_id,revision_id,category_id,effect_type,signed_amount,effective_date) values (?,?,?,?,?,'CONSUMPTION',100,'2024-01-01')",f1,w,event,r1,category);
            db.update("insert into report_effects(id,workspace_id,event_id,revision_id,category_id,effect_type,signed_amount,effective_date,reversal_of) values (?,?,?,?,?,'CONSUMPTION',-100,'2024-01-01',?)",UUID.randomUUID(),w,event,r2,category,f1);
            db.update("insert into report_effects(id,workspace_id,event_id,revision_id,category_id,effect_type,signed_amount,effective_date) values (?,?,?,?,?,'CONSUMPTION',120,'2024-02-01')",UUID.randomUUID(),w,event,r2,category);
        });
        org.flywaydb.core.Flyway.configure().dataSource(url,DATABASE.getUsername(),DATABASE.getPassword()).locations("classpath:db/migration").load().migrate();
        assertThat(db.queryForList("select account_id from report_effects where effective_date='2024-01-01'",UUID.class)).containsExactlyInAnyOrder(a,a);
        assertThat(db.queryForObject("select account_id from report_effects where effective_date='2024-02-01'",UUID.class)).isEqualTo(b);
        assertThat(db.queryForObject("select sum(amount) from ledger_report_contributions where report_scope='ACCOUNT' and measure='CONSUMPTION' and account_id=?",java.math.BigDecimal.class,b)).isEqualByComparingTo("120");
        assertThat(db.queryForObject("select count(*) from ledger_report_contributions where account_id=?",Integer.class,a)).isZero();
        assertThatThrownBy(()->db.update("update report_effects set account_id=?",a)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(()->db.update("insert into report_effects(id,workspace_id,event_id,revision_id,category_id,effect_type,signed_amount,effective_date,reversal_of,account_id) select gen_random_uuid(),workspace_id,event_id,revision_id,category_id,effect_type,-signed_amount,effective_date,id,? from report_effects where effective_date='2024-02-01'",a)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    @Test void launchSizedLedgerProducesBoundedReportsAndIndexedPlans()throws Exception{
        var b=new Browser("capacity",true);String ws=create(b,"PERSONAL"),account=aid(account(b,ws,"Bank","BANK","0","2024-01-01"));UUID w=UUID.fromString(ws),a=UUID.fromString(account),category=category(b,ws,"EXPENSE");
        var tx=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.support.JdbcTransactionManager(jdbc.getDataSource()));
        tx.executeWithoutResult(status->{
            jdbc.execute("set local statement_timeout='120s'");
            jdbc.execute("create temporary table report_fixture on commit drop as select gen_random_uuid() as id,gen_random_uuid() as revision,date '2024-01-01'+(n%366) as day from generate_series(1,9999) n");
            jdbc.update("insert into financial_events(id,workspace_id,kind,current_revision_id,creator_user_id,source,command_id,operation_group_id) select id,?,'EXPENSE',revision,?,'MANUAL',id,id from report_fixture",w,b.actor);
            jdbc.update("insert into event_revisions(id,workspace_id,event_id,revision_no,effective_date,title,amount,actor_user_id,kind) select revision,?,id,1,day,'Synthetic capacity row',0.10,?,'EXPENSE' from report_fixture",w,b.actor);
            jdbc.update("insert into account_postings(id,workspace_id,account_id,event_id,revision_id,signed_amount,effective_date) select gen_random_uuid(),?,?,id,revision,-0.10,day from report_fixture",w,a);
            jdbc.update("insert into report_effects(id,workspace_id,event_id,revision_id,category_id,effect_type,signed_amount,effective_date,account_id) select gen_random_uuid(),?,id,revision,?,'CONSUMPTION',0.10,day,? from report_fixture",w,category,a);
            jdbc.update("update usage_counters set active_event_count=10000 where workspace_id=?",w);
            // This synthetic bulk load jumps from an empty area to its full capacity in one
            // transaction. Refresh statistics before deferred integrity checks execute at commit;
            // cached plans from the small fixtures must not scan all 10,000 rows per event.
            jdbc.execute("analyze financial_events");jdbc.execute("analyze event_revisions");
            jdbc.execute("analyze account_postings");jdbc.execute("analyze report_effects");
        });
        var full=summary(b,ws,"2024-01-01","2024-12-31",null);amount(full,"consumption","999.90");amount(full,"cashOutflow","999.90");
        var trend=b.get(reports(ws)+"/trends?from=2024-01-01&to=2024-12-31&bucket=DAY");assertThat(trend.statusCode()).isEqualTo(200);assertThat(node(trend).get("items").size()).isEqualTo(366);assertThat(trend.body().length()).isLessThan(1200000);
        var page=node(b.get(transactions(ws)+"?from=2024-01-01&to=2024-12-31&reportMeasure=CONSUMPTION&limit=100"));assertThat(page.get("items").size()).isEqualTo(100);assertThat(page.hasNonNull("nextCursor")).isTrue();
        String plan=jdbc.queryForObject("explain (analyze,buffers,format json) select measure,sum(amount) from ledger_report_contributions where workspace_id=? and effective_date='2024-02-01' and report_scope='ACCOUNT' and account_id=? group by measure",String.class,w,a);
        assertThat(plan).contains("Index");Files.writeString(Path.of("target/report-query-plan.json"),plan);
        var exportRows=jdbc.queryForList("select event_id,sum(amount) as contribution from ledger_report_contributions where workspace_id=? and report_scope='AREA' and measure='CONSUMPTION' group by event_id",w);
        assertThat(exportRows.stream().map(row->(java.math.BigDecimal)row.get("contribution")).reduce(java.math.BigDecimal.ZERO,java.math.BigDecimal::add)).isEqualByComparingTo(full.get("consumption").get("amount").asText());
    }

}
