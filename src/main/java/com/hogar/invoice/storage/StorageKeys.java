package com.hogar.invoice.storage;

import java.util.UUID;

/** Las claves de almacenamiento son siempre UUID en forma canónica (minúsculas, con guiones). */
final class StorageKeys {

    private StorageKeys() {
    }

    /** @throws IllegalArgumentException si {@code key} no es un UUID canónico */
    static String require(String key) {
        if (key == null || !isCanonicalUuid(key)) {
            throw new IllegalArgumentException("Storage key must be a canonical UUID");
        }
        return key;
    }

    private static boolean isCanonicalUuid(String key) {
        try {
            return UUID.fromString(key).toString().equals(key);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
