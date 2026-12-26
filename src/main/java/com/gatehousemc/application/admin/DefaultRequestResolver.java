package com.gatehousemc.application.admin;

import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.domain.RequestStatus;
import com.gatehousemc.domain.WhitelistRequest;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.i18n.StatusName;
import com.gatehousemc.port.WorkflowRepository;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** SQLite-backed implementation of the canonical request-reference rules. */
public final class DefaultRequestResolver implements RequestResolver {
    private final WorkflowRepository repository;

    public DefaultRequestResolver(WorkflowRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    @Override
    public RequestResolution resolve(RequestReference reference, ResolutionPurpose purpose) {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(purpose, "purpose");
        return switch (reference.kind()) {
            case UUID -> resolveOne(repository.findById(UUID.fromString(reference.value())), purpose, reference.value());
            case UUID_PREFIX -> resolvePrefix(reference.value(), purpose);
            case USERNAME -> resolveUsername(reference, purpose);
        };
    }

    private RequestResolution resolvePrefix(String prefix, ResolutionPurpose purpose) {
        List<WhitelistRequest> matches = repository.findByIdPrefix(prefix);
        if (matches.isEmpty() && PlayerIdentity.isValidUsername(prefix)) {
            // Names such as "DeadBeef" also look like the start of a request id.
            return resolveUsername(new RequestReference(RequestReference.Kind.USERNAME, prefix), purpose);
        }
        if (matches.isEmpty()) return notFound(Messages.get("resolve.not_found", prefix));
        if (matches.size() > 1) {
            return new RequestResolution(RequestResolution.Outcome.AMBIGUOUS, Optional.empty(), Optional.empty(),
                    Messages.get("resolve.ambiguous", prefix));
        }
        return resolveOne(Optional.of(matches.get(0)), purpose, prefix);
    }

    private RequestResolution resolveUsername(RequestReference reference, ResolutionPurpose purpose) {
        String username = reference.normalizedUsername();
        if (purpose == ResolutionPurpose.SHOW) {
            return resolveOne(repository.findLatestByName(username), purpose, reference.value());
        }
        if (purpose == ResolutionPurpose.APPROVE || purpose == ResolutionPurpose.DENY || purpose == ResolutionPurpose.BLOCK) {
            Optional<WhitelistRequest> active = repository.findActiveByName(username);
            return resolveOne(active.isPresent() ? active : repository.findLatestByName(username), purpose, reference.value());
        }

        Optional<WhitelistRequest> active = repository.findActiveByName(username);
        if (active.isPresent()) {
            return new RequestResolution(RequestResolution.Outcome.ACTIVE_CONFLICT, Optional.empty(), active,
                    Messages.get("resolve.active", purpose.name().toLowerCase(Locale.ROOT), reference.value(), shortId(active.get())));
        }
        Set<RequestStatus> states = purpose == ResolutionPurpose.REOPEN
                ? EnumSet.of(RequestStatus.DENIED, RequestStatus.BLOCKED)
                : EnumSet.of(RequestStatus.APPROVED);
        List<WhitelistRequest> matches = repository.findLatestByNameAndStatuses(username, states, 1);
        return resolveOne(matches.isEmpty() ? repository.findLatestByName(username) : Optional.of(matches.get(0)), purpose, reference.value());
    }

    private RequestResolution resolveOne(Optional<WhitelistRequest> request, ResolutionPurpose purpose, String reference) {
        if (request.isEmpty()) return notFound(Messages.get("resolve.not_found", reference));
        WhitelistRequest value = request.get();
        if (purpose == ResolutionPurpose.SHOW) return found(value);
        RequestAction action = actionFor(purpose);
        if (RequestActionPolicy.allows(value.status(), action)) return found(value);
        return new RequestResolution(RequestResolution.Outcome.INVALID_STATE, Optional.of(value), Optional.empty(),
                invalidStateMessage(value, action));
    }

    private static RequestAction actionFor(ResolutionPurpose purpose) {
        return RequestAction.valueOf(purpose.name());
    }

    private static String invalidStateMessage(WhitelistRequest request, RequestAction action) {
        String username = request.identity().exactUsername();
        String id = shortId(request);
        return Messages.get(switch (action) {
            case APPROVE, DENY, BLOCK -> "resolve.not_pending";
            case REOPEN -> "resolve.not_closed";
            case UNDO -> "resolve.not_approved";
        }, action.name().toLowerCase(Locale.ROOT), username, id, StatusName.of(request.status()));
    }

    private static RequestResolution found(WhitelistRequest request) {
        return new RequestResolution(RequestResolution.Outcome.FOUND, Optional.of(request), Optional.empty(), Messages.get("resolve.found"));
    }

    private static RequestResolution notFound(String message) {
        return new RequestResolution(RequestResolution.Outcome.NOT_FOUND, Optional.empty(), Optional.empty(), message);
    }

    private static String shortId(WhitelistRequest request) {
        return request.id().toString().substring(0, 8);
    }
}
