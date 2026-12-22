package com.gatehousemc.port;

import com.gatehousemc.domain.WhitelistRequest;

/** Tells staff who are playing right now about a new request. Called off the server thread. */
@FunctionalInterface
public interface StaffNotifier {
    StaffNotifier NONE = request -> {};

    void requestCreated(WhitelistRequest request);
}
