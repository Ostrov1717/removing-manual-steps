package com.rentaltracker.service;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.Listing;
import com.rentaltracker.domain.User;
import com.rentaltracker.repository.ItemRepository;

// Browsing the offers of other users
public class ListingService {

    private final ItemRepository items;

    public ListingService(ItemRepository items) {
        this.items = items;
    }

    // A page of listings of other users that are available for rent
    public Page<Listing> browse(User viewer, PageRequest request) {
        return Failures.storage(() -> items.findAvailableListings(viewer.id(), request));
    }


    public Listing get(long itemId) {
        return Failures.storage(() -> items.findListingById(itemId)
                .orElseThrow(() -> new BusinessRuleException(BusinessRuleException.NOT_FOUND, "Item " + itemId + " not found")));
    }
}
