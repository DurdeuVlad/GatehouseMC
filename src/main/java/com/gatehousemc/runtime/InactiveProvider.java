package com.gatehousemc.runtime;

import com.gatehousemc.domain.PublicationRef;
import com.gatehousemc.domain.RequestView;
import com.gatehousemc.port.ApprovalInterface;
import com.gatehousemc.port.ProviderHealth;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Stands in for a provider that is switched off or could not be loaded, so status still lists it. */
record InactiveProvider(String id, ProviderHealth health, String lastActionableError) implements ApprovalInterface {
    @Override
    public CompletionStage<PublicationRef> publish(RequestView request) {
        return CompletableFuture.failedFuture(new IllegalStateException(id + " is unavailable"));
    }

    @Override
    public CompletionStage<Void> update(PublicationRef publication, RequestView request) {
        return CompletableFuture.failedFuture(new IllegalStateException(id + " is unavailable"));
    }

    @Override
    public void start() {}

    @Override
    public void stop() {}
}
