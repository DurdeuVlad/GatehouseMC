package com.gatehousemc.application.admin;

import com.gatehousemc.application.GatehouseStatusService;

import java.util.Optional;
import java.util.concurrent.CompletionStage;

/** Loader-neutral control operations used by every administrative adapter. */
public interface RuntimeControlPort {
    CompletionStage<AdminCommandResult> reload();
    CompletionStage<AdminCommandResult> providerStatus(Optional<String> provider);
    CompletionStage<AdminCommandResult> providerTest(String provider);

    /** Invite link of a connected bot, or empty while it is offline. */
    default Optional<String> botLink(String provider) { return Optional.empty(); }

    /** What the running server looks like right now, when a runtime is attached. */
    default Optional<GatehouseStatusService.Snapshot> status() { return Optional.empty(); }
}
