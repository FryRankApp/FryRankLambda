package com.fryrank.validator;

import lombok.NonNull;
import org.springframework.validation.Errors;
import com.fryrank.model.Review;
import org.springframework.validation.Validator;

import java.time.Instant;
import java.time.format.DateTimeParseException;

import static com.fryrank.Constants.REJECTION_FORMAT_CODE;
import static com.fryrank.Constants.REJECTION_REQUIRED_CODE;

public class ReviewValidator implements Validator {
    public static final String ISO_DATE_TIME = "isoDateTime";
    public static final String ACCOUNT_ID = "accountId";
    public static final String RESTAURANT_ID = "restaurantId";
    public static final String SCORE = "score";
    public static final String TITLE = "title";
    public static final String BODY = "body";
    public static final String ISO_DATE_TIME_REJECTION_FORMAT_REASON = "The provided isoDateTime is not in ISO format.";
    public static final String ACCOUNT_ID_REJECTION_REQUIRED_REASON = "The account ID is required.";
    public static final String RESTAURANT_ID_REJECTION_REQUIRED_REASON = "The restaurant ID is required.";
    public static final String SCORE_REJECTION_REQUIRED_REASON = "The review score is required.";
    public static final String TITLE_REJECTION_REQUIRED_REASON = "The review title is required.";
    public static final String BODY_REJECTION_REQUIRED_REASON = "The review body is required.";


    
    @Override
    public boolean supports(@NonNull Class clazz) {
        return Review.class.isAssignableFrom(clazz);
    }

    @Override
    public void validate(@NonNull Object target, @NonNull Errors errors) {
        Review review = (Review) target;


        // Validate restaurant ID:
        if (review.getRestaurantId() == null) {
            errors.rejectValue(RESTAURANT_ID, REJECTION_REQUIRED_CODE, RESTAURANT_ID_REJECTION_REQUIRED_REASON);
        }

        // Validate user score:
        if (review.getScore() == null) {
            errors.rejectValue(SCORE, REJECTION_REQUIRED_CODE, SCORE_REJECTION_REQUIRED_REASON);
        }

        // Validate review title:
        if (review.getTitle() == null || review.getTitle().isEmpty()) {
            errors.rejectValue(TITLE, REJECTION_REQUIRED_CODE, TITLE_REJECTION_REQUIRED_REASON);
        }

        // Validate review body:
        if (review.getBody() == null || review.getBody().isEmpty()) {
            errors.rejectValue(BODY, REJECTION_REQUIRED_CODE, BODY_REJECTION_REQUIRED_REASON);
        }

        // Validate ISO date time
        String isoDateTime = review.getIsoDateTime();
        if(isoDateTime == null) {
            errors.rejectValue(ISO_DATE_TIME, REJECTION_REQUIRED_CODE);
        }
        else {
            try {
                Instant.parse(isoDateTime);
            }
            catch(DateTimeParseException e) {
                errors.rejectValue(ISO_DATE_TIME, REJECTION_FORMAT_CODE, ISO_DATE_TIME_REJECTION_FORMAT_REASON);
            }
        }

        // Validate account ID
        final String accountId = review.getAccountId();
        if (accountId == null) {
            errors.rejectValue(ACCOUNT_ID, REJECTION_REQUIRED_CODE, ACCOUNT_ID_REJECTION_REQUIRED_REASON);
        }
    }

    // Embed path only (P3): score >= 7 first, then this, then Titan. Does not reject POST.
    public boolean validateBodyLength(Review review) {
        final String body = review.getBody();
        if (body.isEmpty() || body.length() > 2000) {
            return false;
        }
        final int words = body.trim().isEmpty() ? 0 : body.trim().split("\\s+").length;
        return words >= 4;
    }
}

