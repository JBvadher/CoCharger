package com.evshare.payment;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Events sent by the payment provider. Public, but nothing is read before the signature is checked. */
@RestController
@RequestMapping("/api/v1/webhooks")
@Tag(name = "Payment webhooks")
class PaymentWebhookController {

    private static final int MAX_BYTES = 256 * 1024;

    private final PaymentWebhooks webhooks;

    PaymentWebhookController(PaymentWebhooks webhooks) {
        this.webhooks = webhooks;
    }

    @Operation(summary = "Receive a signed provider event (200 also for duplicates; 400 without a valid signature)")
    @PostMapping("/{provider}")
    void receive(@PathVariable String provider, HttpServletRequest request) throws IOException {
        byte[] body = request.getInputStream().readNBytes(MAX_BYTES + 1); // raw: the signature covers these bytes
        if (body.length > MAX_BYTES) {
            throw new ApiException(ErrorCode.PAYLOAD_TOO_LARGE);
        }
        webhooks.receive(provider, body, request::getHeader);
    }
}
