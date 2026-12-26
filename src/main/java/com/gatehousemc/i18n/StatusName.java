package com.gatehousemc.i18n;

import com.gatehousemc.domain.RequestStatus;

import java.util.Locale;

/** The word for a request status in lists and messages. */
public final class StatusName {
    private StatusName() {}

    public static String of(RequestStatus status) {
        return Messages.get("status.name." + status.name().toLowerCase(Locale.ROOT));
    }
}
