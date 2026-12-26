package com.paybot.core.database;

import java.util.regex.Pattern;

/**
 * Validates SQL identifiers such as database names and table prefixes
 * before use in DDL statements.
 *
 * @version 1.0.0
 */
public final class SqlIdentifierValidator {

    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[A-Za-z0-9_]{1,64}$");

    private SqlIdentifierValidator() {
    }

    public static boolean isValid(String identifier) {
        return identifier != null && SAFE_IDENTIFIER.matcher(identifier).matches();
    }

    public static String requireValid(String identifier, String label) {
        if (!isValid(identifier)) {
            throw new IllegalArgumentException("Invalid SQL identifier for " + label);
        }
        return identifier;
    }
}
