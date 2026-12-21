package com.fryrank.model;

import lombok.Data;
import lombok.NonNull;

import java.util.List;

@Data
public class GetRecommendedRestaurantsOutput {

    @NonNull
    private final List<String> restaurantIds;
}
