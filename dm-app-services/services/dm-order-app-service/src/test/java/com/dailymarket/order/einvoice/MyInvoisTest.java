package com.dailymarket.order.einvoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.dailymarket.order.domain.EinvoiceRequest;
import com.dailymarket.order.domain.Order;
import com.dailymarket.order.einvoice.EinvoiceGateway.DocumentStatus;
import com.dailymarket.order.einvoice.EinvoiceGateway.Submission;
import com.dailymarket.order.repository.EinvoiceRequestRepository;
import com.dailymarket.order.repository.OrderItemRepository;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.order.service.PiiCipher;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** LHDN MyInvois client against a mocked HTTP server, and the submission job's state changes. */
class MyInvoisTest {

    private static final String SANDBOX = "https://preprod-api.myinvois.hasil.gov.my";
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-28T02:00:00Z"), ZoneOffset.UTC);
    private final MyInvoisProperties props = new MyInvoisProperties(true, null, null, null, "cid", "secret", "C2584563222",
            "C2584563222", "202001234567", null, null, null, "+60300000000", "hello@dailymarket.com.my", "D-G-08", "Petaling Jaya",
            "47301", null, null);

    @Test
    void tokenIsFetchedOnceAndDocumentsAreSubmittedAndPolled() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SANDBOX + "/connect/token")).andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("grant_type=client_credentials")))
                .andExpect(content().string(containsString("scope=InvoicingAPI")))
                .andRespond(withSuccess("{\"access_token\":\"tok\",\"expires_in\":3600,\"token_type\":\"Bearer\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(SANDBOX + "/api/v1.0/documentsubmissions")).andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer tok"))
                .andExpect(header("onbehalfof", "C2584563222"))
                .andExpect(jsonPath("$.documents[0].format").value("JSON"))
                .andExpect(jsonPath("$.documents[0].codeNumber").value("DM-12345678"))
                .andExpect(jsonPath("$.documents[0].documentHash").value(MyInvoisClient.sha256("{}".getBytes(StandardCharsets.UTF_8))))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"submissionUid\":\"S1\",\"acceptedDocuments\":[{\"uuid\":\"U1\",\"invoiceCodeNumber\":\"DM-12345678\"}],\"rejectedDocuments\":[]}"));
        server.expect(requestTo(SANDBOX + "/api/v1.0/documents/U1/details")).andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer tok"))
                .andRespond(withSuccess("{\"uuid\":\"U1\",\"status\":\"Valid\",\"longId\":\"L9\"}", MediaType.APPLICATION_JSON));

        MyInvoisClient client = new MyInvoisClient(builder, props, clock);
        Submission s = client.submit("DM-12345678", "{}");
        DocumentStatus st = client.status("U1");

        assertThat(s).isEqualTo(new Submission(true, "S1", "U1", null));
        assertThat(st.valid()).isTrue();
        assertThat(st.link()).isEqualTo("https://preprod.myinvois.hasil.gov.my/U1/share/L9");
        server.verify();
    }

    @Test
    void rejectedSubmissionCarriesTheError() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SANDBOX + "/connect/token")).andRespond(withSuccess("{\"access_token\":\"tok\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(SANDBOX + "/api/v1.0/documentsubmissions")).andRespond(withStatus(HttpStatus.ACCEPTED)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"submissionUid\":\"S2\",\"acceptedDocuments\":[],\"rejectedDocuments\":[{\"invoiceCodeNumber\":\"DM-1\",\"error\":{\"code\":\"BadArgument\"}}]}"));
        Submission s = new MyInvoisClient(builder, props, clock).submit("DM-1", "{}");
        assertThat(s.accepted()).isFalse();
        assertThat(s.error()).contains("BadArgument");
    }

    @Test
    void ublDocumentHasTheMandatoryParts() {
        String json = UblInvoiceBuilder.build(new UblInvoiceBuilder.Invoice("DM-12345678", OffsetDateTime.now(clock),
                new UblInvoiceBuilder.Buyer("Aina Trading Sdn Bhd", "C2345678901", "202301012345", "a@b.my", "12 Jalan Ampang", "0123"),
                List.of(new UblInvoiceBuilder.Line("Wild Grouper (500 g)", 1, new BigDecimal("45.00"), BigDecimal.ZERO)),
                new BigDecimal("53.00"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("8.00")), props);
        assertThat(json).contains("\"_D\":\"urn:oasis:names:specification:ubl:schema:xsd:Invoice-2\"")
                .contains("\"listVersionID\":\"1.0\"").contains("C2584563222").contains("C2345678901")
                .contains("\"IssueDate\":[{\"_\":\"2026-11-28\"}]").contains("Wild Grouper (500 g)").contains("Delivery");
    }

    @Test
    void jobSubmitsThenIssuesFromTheValidStatus() {
        EinvoiceRequestRepository einvoices = mock(EinvoiceRequestRepository.class);
        OrderRepository orders = mock(OrderRepository.class);
        OrderItemRepository items = mock(OrderItemRepository.class);
        EinvoiceGateway gateway = mock(EinvoiceGateway.class);
        PiiCipher cipher = mock(PiiCipher.class);
        when(cipher.decrypt(any())).thenReturn("C2345678901");
        EinvoiceRequest e = new EinvoiceRequest();
        e.setId(5L);
        e.setOrderId(7L);
        e.setBuyerName("Aina");
        e.setBuyerEmail("a@b.my");
        e.setBillingAddress("");
        Order o = new Order();
        o.setId(7L);
        o.setOrderNumber("DM-12345678");
        o.setTotalAmount(new BigDecimal("53.00"));
        when(orders.findById(7L)).thenReturn(Optional.of(o));
        when(items.findByOrderIdOrderByLineNumber(7L)).thenReturn(List.of());
        when(gateway.submit(any(), any())).thenReturn(new Submission(true, "S1", "U1", null));
        when(gateway.status("U1")).thenReturn(new DocumentStatus("Valid", "L9", "https://x/U1/share/L9", null));
        EinvoiceSubmissionJob job = new EinvoiceSubmissionJob(einvoices, orders, items, gateway, cipher, props, null, clock);

        job.submit(e);
        assertThat(e.getStatus()).isEqualTo("submitted");
        assertThat(e.getUin()).isEqualTo("U1");
        job.poll(e);
        assertThat(e.getStatus()).isEqualTo("issued");
        assertThat(e.getQrUrl()).isEqualTo("https://x/U1/share/L9");
        assertThat(e.getIssuedAt()).isNotNull();
    }
}
