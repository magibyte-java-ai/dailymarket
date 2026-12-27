package com.dailymarket.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.dailymarket.payment.config.Ipay88Properties;
import com.dailymarket.platform.error.ApiException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** iPay88 server-to-server calls (live mode) against a mocked HTTP server. */
class Ipay88LiveApiTest {

    private static final String BASE = "https://payment.ipay88.com.my";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final Ipay88Gateway gateway = new Ipay88Gateway(new Ipay88Properties("M0000", "secret", null, null, null, false, null), builder);

    @Test
    void requeryAnswers() {
        server.expect(requestTo(BASE + "/epayment/enquiry.asp?MerchantCode=M0000&RefNo=DM-888801&Amount=78.92"))
                .andExpect(method(HttpMethod.GET)).andRespond(withSuccess("00", MediaType.TEXT_PLAIN));
        server.expect(requestTo(BASE + "/epayment/enquiry.asp?MerchantCode=M0000&RefNo=DM-888802&Amount=61.40"))
                .andRespond(withSuccess("M88Admin", MediaType.TEXT_PLAIN));
        server.expect(requestTo(BASE + "/epayment/enquiry.asp?MerchantCode=M0000&RefNo=DM-888803&Amount=10.00"))
                .andRespond(withSuccess("Payment fail", MediaType.TEXT_PLAIN));
        server.expect(requestTo(BASE + "/epayment/enquiry.asp?MerchantCode=M0000&RefNo=DM-888804&Amount=10.00"))
                .andRespond(withServerError());

        assertThat(gateway.requery("DM-888801", new BigDecimal("78.92"))).isEqualTo(new PaymentGateway.Requery(true, false, "00"));
        assertThat(gateway.requery("DM-888802", new BigDecimal("61.40")).pending()).isTrue();
        PaymentGateway.Requery fail = gateway.requery("DM-888803", new BigDecimal("10"));
        assertThat(fail.paid()).isFalse();
        assertThat(fail.pending()).isFalse();
        assertThat(gateway.requery("DM-888804", new BigDecimal("10")).pending()).isTrue();   // unreachable: try again later
        server.verify();
    }

    @Test
    void voidAndRefundAreSignedFormPosts() {
        String sig = Ipay88Gateway.sha256("secret" + "M0000" + "T123" + "630" + "MYR");
        server.expect(requestTo(BASE + "/ePayment/WebService/VoidAPI/Void")).andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("Signature=" + sig)))
                .andExpect(content().string(containsString("Amount=6.30")))
                .andRespond(withSuccess("<Status>00</Status>", MediaType.TEXT_XML));
        server.expect(requestTo(BASE + "/ePayment/WebService/RefundAPI/Refund")).andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("RefundNo=RF-1")))
                .andRespond(withSuccess("<Status>00</Status>", MediaType.TEXT_XML));

        PaymentGateway.Result v = gateway.voidAuthorization("T123", "DM-888801", new BigDecimal("6.30"));
        PaymentGateway.Result r = gateway.refund("T123", "DM-888801", "RF-1", new BigDecimal("6.30"));

        assertThat(v.completed()).isTrue();
        assertThat(v.reference()).isEqualTo("T123-V");
        assertThat(r.completed()).isFalse();            // iPay88 settles refunds later: "processing"
        server.verify();
    }

    @Test
    void refusedCaptureIsABusinessError() {
        server.expect(requestTo(BASE + "/ePayment/WebService/CaptureAPI/Capture")).andRespond(withSuccess("<Status>99</Status>", MediaType.TEXT_XML));
        assertThatThrownBy(() -> gateway.capture("T1", "DM-1", new BigDecimal("5")))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("GATEWAY_REFUSED"));
    }
}
