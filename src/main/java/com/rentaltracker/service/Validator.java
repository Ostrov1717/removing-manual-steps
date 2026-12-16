package com.rentaltracker.service;

// Validator of an entity's input: all rules for one entity (User, Item, Rental) live in one class.
public interface Validator<T> {
    T validate(T input);
}
