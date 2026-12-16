package com.rentaltracker.service;

class FieldRules {

    private FieldRules() {
    }

    // A required text: trimmed, not empty (also not made of spaces only), no longer than max.
    static String requiredText(String entity, String field, String label, String value, int max) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty()) {
            throw new ValidationException(entity, field, "empty", label + " must not be empty.");
        }
        return limited(entity, field, label, text, max);
    }

    // An optional text: may be empty, but not longer than max.
    static String optionalText(String entity, String field, String label, String value, int max) {
        String text = value == null ? "" : value.trim();
        return limited(entity, field, label, text, max);
    }

    private static String limited(String entity, String field, String label, String text, int max) {
        if (text.length() > max) {
            throw new ValidationException(entity, field, "too_long",
                    label + " must be at most " + max + " characters.");
        }
        return text;
    }
}
