package com.gatehousemc.application.admin;

import com.gatehousemc.application.GatehouseStatusService.ProviderSnapshot;
import com.gatehousemc.application.GatehouseStatusService.Snapshot;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.port.ProviderHealth;

/** Turns a runtime snapshot into the answer to "does everything work?". */
final class StatusText {
    private StatusText() {}

    static String render(Snapshot snapshot) {
        StringBuilder text = new StringBuilder(Messages.get(
                snapshot.sqliteHealthy() ? "status.working" : "status.storage_problem", snapshot.version()));
        text.append('\n').append(Messages.get("status.waiting", snapshot.activeRequests()));
        for (ProviderSnapshot provider : snapshot.providers()) {
            text.append('\n').append(provider(provider));
        }
        boolean anyProvider = snapshot.providers().stream().anyMatch(provider ->
                provider.state() != ProviderHealth.DISABLED && provider.state() != ProviderHealth.SETUP_REQUIRED);
        if (anyProvider && snapshot.pendingOutbox() > 0) {
            text.append('\n').append(Messages.get("status.unsent", snapshot.pendingOutbox()));
        }
        return text.toString();
    }

    private static String provider(ProviderSnapshot provider) {
        String name = Character.toUpperCase(provider.id().charAt(0)) + provider.id().substring(1);
        return switch (provider.state()) {
            case DISABLED, STOPPED -> Messages.get("status.provider.off", name, provider.id());
            case SETUP_REQUIRED -> Messages.get("status.provider.setup", name, provider.id());
            case HEALTHY -> Messages.get("status.provider.working", name);
            case STARTING -> Messages.get("status.provider.starting", name);
            case DEGRADED, UNAVAILABLE -> Messages.get("status.provider.problem", name, provider.problem());
        };
    }
}
