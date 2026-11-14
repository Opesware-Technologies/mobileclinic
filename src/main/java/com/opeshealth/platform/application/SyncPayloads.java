package com.opeshealth.platform.application;

import java.util.function.Function;
import tools.jackson.databind.json.JsonMapper;

/** Helpers shared by {@link EntitySyncHandler} implementations: parse a payload (the REST wire format) or reject it with a client-visible reason. Nothing is written when these throw. */
public final class SyncPayloads {
    private SyncPayloads() {}

    public static <T> T parse(JsonMapper mapper, String json, Class<T> type) {
        try {
            T v = mapper.readValue(json, type);
            if (v == null) throw new SyncRejectedException("invalid payload");
            return v;
        } catch (SyncRejectedException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new SyncRejectedException("invalid payload");
        }
    }

    /** Null-safe vocabulary parse: null stays null (the service decides whether it is required); an unknown value rejects the change. */
    public static <E> E vocab(String value, Function<String, E> fromDb, String field) {
        if (value == null) return null;
        try {
            return fromDb.apply(value);
        } catch (RuntimeException e) {
            throw new SyncRejectedException("invalid " + field);
        }
    }

    /** Runs a service call, mapping the module's own refusal (and bad values) to a sync rejection; the batch continues. */
    public static void run(Runnable r, Class<? extends RuntimeException> moduleException) {
        try {
            r.run();
        } catch (SyncRejectedException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw new SyncRejectedException("invalid value");
        } catch (RuntimeException e) {
            if (moduleException.isInstance(e)) throw new SyncRejectedException(e.getMessage());
            throw e;
        }
    }
}
