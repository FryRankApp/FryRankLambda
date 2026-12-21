package com.fryrank;

import java.util.Set;

/**
 * Constants used throughout the application.
 */
public class Constants {

    // AWS
    public static final String AWS_REGION_ENV_VAR = "AWS_REGION";
    public static final String DEFAULT_AWS_REGION = "us-west-2";

    public static final String ISO_DATE_TIME = "isoDateTime";

    // SSM Parameter Store
    public static final String DATABASE_URI_PARAMETER_NAME_ENV_VAR = "SSM_DATABASE_URI_PARAMETER_KEY";
    public static final String GOOGLE_CLIENT_ID_PARAMETER_NAME_ENV_VAR = "SSM_GOOGLE_CLIENT_ID_PARAMETER_KEY";
    public static final String SSM_DISABLE_AUTH_PARAMETER_NAME_ENV_VAR = "SSM_DISABLE_AUTH_PARAMETER_KEY";

    // Input Validator
    public static final String GENERIC_VALIDATOR_ERROR_MESSAGE = "Encountered error while validating API input.";
    public static final String REVIEW_VALIDATOR_ERRORS_OBJECT_NAME = "review";
    public static final String DELETE_REVIEW_REQUEST_VALIDATOR_ERRORS_OBJECT_NAME = "DeleteReviewRequest";
    public static final String USER_METADATA_VALIDATOR_ERRORS_OBJECT_NAME = "userMetadata";
    public static final String PUT_REACTION_REQUEST_VALIDATOR_ERRORS_OBJECT_NAME = "putReactionRequest";
    public static final String REJECTION_REQUIRED_CODE = "field.required";
    public static final String REJECTION_FORMAT_CODE = "field.invalidFormat";

    // MongoDB keys
    public static final String ACCOUNT_ID_KEY = "accountId";

    // DynamoDB attribute names
    public static final String RESTAURANT_ID_KEY = "restaurantId";
    public static final String IDENTIFIER_KEY = "identifier";
    public static final String ISO_DATE_TIME_KEY = "isoDateTime";
    public static final String TOTAL_SCORE_KEY = "totalScore";
    public static final String REVIEW_COUNT_KEY = "reviewCount";
    public static final String AVERAGE_SCORE_KEY = "averageScore";
    public static final String SCORE_KEY = "score";
    public static final String TITLE_KEY = "title";
    public static final String BODY_KEY = "body";
    public static final String USERNAME_KEY = "username";
    public static final String IS_REVIEW_KEY = "isReview";
    public static final String IS_REVIEW_VALUE = "true";
    public static final String TAGS_KEY = "tags";
    public static final String BODY_EMBEDDING_KEY = "bodyEmbedding";
    public static final String EMBED_ELIGIBLE_KEY = "embedEligible";
    public static final String TITAN_EMBED_MODEL_ID = "amazon.titan-embed-text-v2:0";
    public static final int TITAN_EMBED_DIMENSIONS = 256;
    public static final int TITAN_EMBED_BODY_CHAR_LIMIT = 500;
    public static final double EMBED_MIN_SCORE = 7.0;
    public static final String VECTOR_OPS_PK = "VECTOR_OPS";
    public static final String VECTOR_OPS_COUNT_KEY = "count";
    public static final int VECTOR_OPS_MONTHLY_CAP = 1000;

    // DynamoDB Ranking table identifiers
    public static final String REVIEW_IDENTIFIER_PREFIX = "REVIEW:";
    public static final String AGGREGATE_IDENTIFIER = "AGGREGATE";

    // DynamoDB table names
    public static final String RANKINGS_TABLE_NAME = "fryrank-app-rankings";
    public static final String USER_METADATA_TABLE_NAME = "fryrank-app-user-metadata";
    /** Per-viewer reaction rows: PK viewerAccountId, SK reviewId. */
    public static final String REACTIONS_TABLE_NAME = "fryrank-app-reactions";

    /** Partition key on reactions table — user performing the reaction (viewer). */
    public static final String VIEWER_ACCOUNT_ID_KEY = "viewerAccountId";

    /** Sort key on reactions table — matches the review id. */
    public static final String REVIEW_ID_KEY = "reviewId";

    /** Map attribute on rankings review items storing public reaction totals. */
    public static final String REACTION_COUNTS_KEY = "reactionCounts";

    /** Field names inside reactionCounts map and boolean flags on reaction items. */
    public static final String THUMBS_UP_KEY = "thumbsUp";
    public static final String THUMBS_DOWN_KEY = "thumbsDown";
    public static final String HEART_KEY = "heart";

    // DynamoDB GSI names
    public static final String RESTAURANT_ID_TIME_INDEX = "restaurantId-time-index";
    public static final String ACCOUNT_ID_TIME_INDEX = "accountId-time-index";
    public static final String RECENT_REVIEWS_INDEX = "recent-reviews-index";
    public static final String REVIEW_BODY_EMBEDDING_INDEX = "review-body-embedding-index";
    public static final int SEARCH_VECTORS_TOP_K = 3;
    public static final int RECOMMENDED_RESTAURANT_LIMIT = 3;
    public static final String RECOMMENDED_PLACE_IDS_KEY = "recommendedPlaceIds";
    public static final String RECOMMENDED_AT_KEY = "recommendedAt";
    public static final int RECOMMENDATION_CACHE_DAYS = 30;

    // Handler class names
    public static final String ADD_NEW_REVIEW_HANDLER = "AddNewReviewForRestaurantHandler";
    public static final String DELETE_EXISTING_REVIEW_HANDLER = "DeleteReviewHandler";
    public static final String GET_ALL_REVIEWS_HANDLER = "GetAllReviewsHandler";

    // Pagination
    public static final int DEFAULT_PAGE_LIMIT = 10;
    public static final int MAX_PAGE_LIMIT = 100;
    public static final String GET_AGGREGATE_REVIEW_HANDLER = "GetAggregateReviewInformationHandler";
    public static final String GET_RECENT_REVIEWS_HANDLER = "GetRecentReviewsHandler";
    public static final String GET_PUBLIC_USER_METADATA_HANDLER = "GetPublicUserMetadataHandler";
    public static final String PUT_PUBLIC_USER_METADATA_HANDLER = "PutPublicUserMetadataHandler";
    public static final String UPSERT_PUBLIC_USER_METADATA_HANDLER = "UpsertPublicUserMetadataHandler";
    public static final String PUT_REACTION_HANDLER = "PutReactionHandler";
    public static final String GET_RECOMMENDED_RESTAURANTS_HANDLER = "GetRecommendedRestaurantsHandler";

    // Allowed Origins
    public static final String LOCALHOST = "http://localhost:3000";
    public static final String FRYRANK_SANDBOX_MATT = "https://d3mznj1yywvp2h.cloudfront.net";
    public static final String FRYRANK_STAGE_OXYSERVER = "https://fryrank-beta-stage.oxyserver.com";
    public static final String FRYRANK_STAGE_CLOUDFRONT = "https://d1jqnaqp1g7d1o.cloudfront.net";
    public static final String FRYRANK_BETA = "https://beta.fryrank.app";
    public static final String FRYRANK_BETA_STAGE_ALT_URL = "https://pure-temple-61679-beta-stage-84eefac76015.herokuapp.com";
    public static final String FRYRANK_PROD_OXYSERVER = "https://fryrank.oxyserver.com";
    public static final String FRYRANK_PROD = "https://fryrank.app";
    public static final String FRYRANK_PROD_WWW = "https://www.fryrank.app";
    public static final String FRYRANK_PROD_ALT_URL = "https://pure-temple-61679-98a4d5c2d04e.herokuapp.com";
    public static final String FRYRANK_PROD_CLOUDFRONT = "https://d3h6a05rzfj3y8.cloudfront.net";
    public static final String FRYRANK_CLOUDFRONT = "https://d34zj8wsl0pw71.cloudfront.net"; //Alma's testing
    public static final Set<String> ALLOWED_ORIGINS = Set.of(
        LOCALHOST,
        FRYRANK_SANDBOX_MATT,
        FRYRANK_STAGE_OXYSERVER,
        FRYRANK_BETA_STAGE_ALT_URL,
        FRYRANK_BETA,
        FRYRANK_STAGE_CLOUDFRONT,
        FRYRANK_PROD,
        FRYRANK_PROD_ALT_URL,
        FRYRANK_PROD_CLOUDFRONT,
        FRYRANK_PROD_OXYSERVER,
        FRYRANK_PROD_WWW,
        FRYRANK_CLOUDFRONT
    );

    // Authorization Error Messages
    public static final String AUTH_ERROR_MISSING_OR_INVALID_HEADER = "Unauthorized: Missing or invalid authorization header";
    public static final String AUTH_ERROR_INVALID_TOKEN = "Unauthorized: Invalid token";
    public static final String AUTH_ERROR_VERIFICATION_FAILED = "Unauthorized: Token verification failed";

    // Headers
    public static final String HEADER_ACCESS_CONTROL_ALLOW_ORIGIN = "Access-Control-Allow-Origin";
    public static final String HEADER_ACCESS_CONTROL_ALLOW_METHODS = "Access-Control-Allow-Methods";
    public static final String HEADER_ACCESS_CONTROL_ALLOW_HEADERS = "Access-Control-Allow-Headers";
    public static final String ALLOWED_METHODS = "GET, POST, PUT, OPTIONS";
    public static final String ORIGIN = "origin";
    public static final String CONTENT_TYPE = "Content-Type";
}
