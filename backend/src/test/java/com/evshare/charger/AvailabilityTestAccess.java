package com.evshare.charger;

import com.evshare.security.CurrentUser;
import java.time.Instant;
import org.springframework.context.ApplicationContext;

/** Lets booking tests act as a host through the real availability service. */
public final class AvailabilityTestAccess {

    private AvailabilityTestAccess() {
    }

    public static void block(ApplicationContext context, CurrentUser host, long chargerId, Instant start, Instant end) {
        context.getBean(AvailabilityService.class).addBlock(host, chargerId,
                new BlockRequest(BlockType.BLOCKED, null, null, start.toString(), end.toString(), "Test"));
    }
}
