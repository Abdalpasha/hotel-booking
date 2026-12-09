package com.example.hotelbooking.common;

import java.util.List;

public record GuestParty(int adults, List<Integer> childrenAges) {
    public GuestParty {
        if (adults < 1 || adults > 20) {
            throw new IllegalArgumentException("Adults must be between 1 and 20");
        }
        childrenAges = childrenAges == null ? List.of() : childrenAges;
        if (childrenAges.size() > 20 || childrenAges.stream()
                .anyMatch(age -> age == null || age < 0 || age > 120)) {
            throw new IllegalArgumentException("Provide at most 20 ages, each between 0 and 120");
        }
        childrenAges = List.copyOf(childrenAges);
    }

    public int adultCount() {
        return adults + (int) childrenAges.stream().filter(age -> age >= 18).count();
    }

    public int childCount() {
        return (int) childrenAges.stream().filter(age -> age < 18).count();
    }
}
