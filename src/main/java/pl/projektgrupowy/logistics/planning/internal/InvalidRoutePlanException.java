package pl.projektgrupowy.logistics.planning.internal;

import java.util.List;

class InvalidRoutePlanException extends RuntimeException {

    private final List<FieldValidationError> errors;

    InvalidRoutePlanException(String message, List<FieldValidationError> errors) {
        super(message);
        this.errors = List.copyOf(errors);
    }

    List<FieldValidationError> getErrors() {
        return errors;
    }

    record FieldValidationError(String field, String message) {}
}
