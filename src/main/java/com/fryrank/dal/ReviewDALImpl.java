package com.fryrank.dal;

import com.fryrank.model.AggregateRanking;
import com.fryrank.model.AggregateReviewFilter;
import com.fryrank.model.AggregateReviewInformation;
import com.fryrank.model.DeleteReviewRequest;
import com.fryrank.model.GetAggregateReviewInformationOutput;
import com.fryrank.model.GetAllReviewsOutput;
import com.fryrank.model.GetRecommendedRestaurantsOutput;
import com.fryrank.model.MyReactions;
import com.fryrank.model.PublicUserMetadata;
import com.fryrank.model.PutReactionResult;
import com.fryrank.model.ReactionCounts;
import com.fryrank.model.Review;
import com.fryrank.model.ReviewFilter;
import com.fryrank.model.enums.ReactionAction;
import com.fryrank.model.enums.ReactionType;
import com.fryrank.model.exceptions.NotFoundException;
import com.fryrank.validator.ReviewValidator;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import lombok.NonNull;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.InvokeModelRequest;
import software.amazon.awssdk.services.bedrockruntime.model.InvokeModelResponse;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.BatchGetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.BatchGetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.Delete;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.KeysAndAttributes;
import software.amazon.awssdk.services.dynamodb.model.Put;
import software.amazon.awssdk.services.dynamodb.model.DeleteItemRequest;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryResponse;
import software.amazon.awssdk.services.dynamodb.model.SearchResultItem;
import software.amazon.awssdk.services.dynamodb.model.SearchVectorsRequest;
import software.amazon.awssdk.services.dynamodb.model.SearchVectorsResponse;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static com.fryrank.Constants.ACCOUNT_ID_KEY;
import static com.fryrank.Constants.ACCOUNT_ID_TIME_INDEX;
import static com.fryrank.Constants.AGGREGATE_IDENTIFIER;
import static com.fryrank.Constants.AVERAGE_SCORE_KEY;
import static com.fryrank.Constants.BODY_EMBEDDING_KEY;
import static com.fryrank.Constants.BODY_KEY;
import static com.fryrank.Constants.EMBED_MIN_SCORE;
import static com.fryrank.Constants.HEART_KEY;
import static com.fryrank.Constants.IDENTIFIER_KEY;
import static com.fryrank.Constants.ISO_DATE_TIME;
import static com.fryrank.Constants.IS_REVIEW_KEY;
import static com.fryrank.Constants.IS_REVIEW_VALUE;
import static com.fryrank.Constants.RANKINGS_TABLE_NAME;
import static com.fryrank.Constants.REACTIONS_TABLE_NAME;
import static com.fryrank.Constants.REACTION_COUNTS_KEY;
import static com.fryrank.Constants.RECENT_REVIEWS_INDEX;
import static com.fryrank.Constants.RECOMMENDED_AT_KEY;
import static com.fryrank.Constants.RECOMMENDED_PLACE_IDS_KEY;
import static com.fryrank.Constants.RECOMMENDED_RESTAURANT_LIMIT;
import static com.fryrank.Constants.RECOMMENDATION_CACHE_DAYS;
import static com.fryrank.Constants.RESTAURANT_ID_KEY;
import static com.fryrank.Constants.REVIEW_BODY_EMBEDDING_INDEX;
import static com.fryrank.Constants.SEARCH_VECTORS_TOP_K;
import static com.fryrank.Constants.RESTAURANT_ID_TIME_INDEX;
import static com.fryrank.Constants.REVIEW_COUNT_KEY;
import static com.fryrank.Constants.REVIEW_IDENTIFIER_PREFIX;
import static com.fryrank.Constants.REVIEW_ID_KEY;
import static com.fryrank.Constants.SCORE_KEY;
import static com.fryrank.Constants.TAGS_KEY;
import static com.fryrank.Constants.THUMBS_DOWN_KEY;
import static com.fryrank.Constants.THUMBS_UP_KEY;
import static com.fryrank.Constants.TITAN_EMBED_BODY_CHAR_LIMIT;
import static com.fryrank.Constants.TITAN_EMBED_DIMENSIONS;
import static com.fryrank.Constants.TITAN_EMBED_MODEL_ID;
import static com.fryrank.Constants.TITLE_KEY;
import static com.fryrank.Constants.VIEWER_ACCOUNT_ID_KEY;
import static com.fryrank.Constants.USERNAME_KEY;
import static com.fryrank.Constants.USER_METADATA_TABLE_NAME;
import static com.fryrank.Constants.VECTOR_OPS_PK;
import static com.fryrank.Constants.VECTOR_OPS_COUNT_KEY;
import static com.fryrank.Constants.VECTOR_OPS_MONTHLY_CAP;

@Repository
@Log4j2
public class ReviewDALImpl implements ReviewDAL {
    /**
     * The Rankings table combines Rankings with Aggregate data about rankings for a restaurant. This is all included
     * in the same table to simplify queries and streamline amount of DB calls.
     *
     * **Rankings Table**
     * restaurantId (PK) | identifier (SK) | timestamp | isReview | accountId | username | totalScore | reviewCount | averageScore | etc attributes
     * -- | -- | -- | -- | -- | -- | -- | -- | -- | --
     * res1 | REVIEW:acc1 | 2024-07-15 | true | acc1 | user1 | | | |
     * res3 | REVIEW:acc1 | 2024-08-10 | true | acc1 | user1 | | | |
     * res2 | REVIEW:acc2 | 2024-07-18 | true | acc2 | user2 | | | |
     * res3 | REVIEW:acc3 | 2024-07-03 | true | acc3 | user3 | | | |
     * res1 | AGGREGATE | AGGREGATE | | | | 100 | 10 | 10
     * res2 | AGGREGATE | AGGREGATE | | | | 6 | 10 | 0.6
     *
     */

    private static final int MAX_AGGREGATE_UPDATE_RETRIES = 3;

    private static final int MAX_PUT_REACTION_RETRIES = 5;

    private final DynamoDbClient dynamoDb;
    private final BedrockRuntimeClient bedrockRuntime;
    private final ReviewValidator reviewValidator;
    private final Gson gson;

    public ReviewDALImpl(final DynamoDbClient dynamoDb) {
        this(dynamoDb, null);
    }

    public ReviewDALImpl(final DynamoDbClient dynamoDb, final BedrockRuntimeClient bedrockRuntime) {
        this.dynamoDb = dynamoDb;
        this.bedrockRuntime = bedrockRuntime;
        this.reviewValidator = new ReviewValidator();
        this.gson = new Gson();
    }

    @Override
    public GetAllReviewsOutput getAllReviewsByRestaurantId(@NonNull final String restaurantId, final Integer limit, final String cursor, @NonNull final ReviewFilter filter) {
        log.info("Getting reviews for restaurantId: {} with limit: {}, cursor: {}, filter: {}", restaurantId, limit, cursor, filter);
        return queryReviews(RESTAURANT_ID_TIME_INDEX, RESTAURANT_ID_KEY, restaurantId, limit, cursor, filter);
    }

    @Override
    public GetAllReviewsOutput getAllReviewsByAccountId(@NonNull final String accountId, final Integer limit, final String cursor, @NonNull final ReviewFilter filter) {
        log.info("Getting reviews for accountId: {} with limit: {}, cursor: {}, filter: {}", accountId, limit, cursor, filter);
        return queryReviews(ACCOUNT_ID_TIME_INDEX, ACCOUNT_ID_KEY, accountId, limit, cursor, filter);
    }

    private GetAllReviewsOutput queryReviews(String indexName, String keyAttribute, String keyValue, Integer limit, String cursor, ReviewFilter filter) {
        final Map<String, String> exprAttrNames = new HashMap<>();
        exprAttrNames.put("#key", keyAttribute);

        final Map<String, AttributeValue> exprAttrValues = new HashMap<>();
        exprAttrValues.put(":value", AttributeValue.builder().s(keyValue).build());

        final String keyCondition;
        if (cursor != null && !cursor.isEmpty()) {
            exprAttrNames.put("#dt", ISO_DATE_TIME);
            exprAttrValues.put(":cursor", AttributeValue.builder().s(cursor).build());
            keyCondition = "#key = :value AND #dt < :cursor";
        } else {
            keyCondition = "#key = :value";
        }

        final QueryRequest.Builder requestBuilder = QueryRequest.builder()
                .tableName(RANKINGS_TABLE_NAME)
                .indexName(indexName)
                .keyConditionExpression(keyCondition)
                // TODO(FRY-114): Temporary filter expression because we have not yet converted over outputs to use the
                //  new Ranking model objects. Once we convert outputs to use Ranking objects, we can remove this
                .filterExpression(buildFilterExpression(Optional.of("attribute_exists(isReview)"), filter, exprAttrNames, exprAttrValues))
                .expressionAttributeNames(exprAttrNames)
                .expressionAttributeValues(exprAttrValues)
                .scanIndexForward(false);  // Most recent first

        if (limit != null) {
            requestBuilder.limit(limit);
        }

        final QueryResponse response = dynamoDb.query(requestBuilder.build());

        final List<Map<String, AttributeValue>> items = response.items();
        final Map<String, AttributeValue> lek = response.lastEvaluatedKey();
        String nextCursor = null;
        if (lek != null && !lek.isEmpty() && !items.isEmpty()) {
            final AttributeValue lastDateTime = items.getLast().get(ISO_DATE_TIME);
            if (lastDateTime != null) {
                nextCursor = URLEncoder.encode(lastDateTime.s(), StandardCharsets.UTF_8);
            }
        }

        return mapItemsToReviewsWithUserMetadata(items, nextCursor);
    }

    @Override
    public List<Review> getAndFillViewerReactions(
            @NonNull final String viewerAccountId,
            @NonNull final List<Review> reviews
    ) {
        if (reviews.isEmpty()) {
            return reviews;
        }
        final Map<String, MyReactions> byReviewId = batchGetReactionsForViewer(viewerAccountId, reviews);
        return reviews.parallelStream()
                .map(r -> {
                    r.setMyReactions(byReviewId.getOrDefault(r.getReviewId(), MyReactions.none()));
                    return r;
                })
                .collect(Collectors.toList());
    }

    @Override
    public GetAllReviewsOutput getRecentReviews(@NonNull final Integer count, @NonNull final ReviewFilter filter) {
        log.info("Getting {} recent reviews with filter: {}", count, filter);

        final Map<String, String> exprAttrNames = new HashMap<>();
        exprAttrNames.put("#ir", IS_REVIEW_KEY);

        final Map<String, AttributeValue> exprAttrValues = new HashMap<>();
        exprAttrValues.put(":isReview", AttributeValue.builder().s(IS_REVIEW_VALUE).build());

        final QueryRequest request = QueryRequest.builder()
                .tableName(RANKINGS_TABLE_NAME)
                .indexName(RECENT_REVIEWS_INDEX)
                // #ir is an expression attribute placeholder for the isReview attribute.
                .keyConditionExpression("#ir = :isReview")
                .filterExpression(buildFilterExpression(Optional.empty(), filter, exprAttrNames, exprAttrValues))
                .expressionAttributeNames(exprAttrNames)
                .expressionAttributeValues(exprAttrValues)
                .scanIndexForward(false)  // Descending by isoDateTime (most recent first)
                .limit(count)
                .build();

        final QueryResponse response = dynamoDb.query(request);
        return mapItemsToReviewsWithUserMetadata(response.items(), null);
    }

    /** Load the source REVIEW if it exists and has a bodyEmbedding. Otherwise null. */
    private Map<String, AttributeValue> validateSearch(@NonNull final String reviewId) {
        final String[] keyParts = toReviewKeyParts(reviewId);
        final Map<String, AttributeValue> sourceItem = dynamoDb.getItem(GetItemRequest.builder()
                .tableName(RANKINGS_TABLE_NAME)
                .key(Map.of(
                        RESTAURANT_ID_KEY, AttributeValue.builder().s(keyParts[0]).build(),
                        IDENTIFIER_KEY, AttributeValue.builder().s(keyParts[1]).build()
                ))
                .build()).item();

        if (sourceItem == null || sourceItem.isEmpty()) {
            return null;
        }

        final AttributeValue embeddingAttr = sourceItem.get(BODY_EMBEDDING_KEY);
        if (embeddingAttr == null || !embeddingAttr.hasL() || embeddingAttr.l().isEmpty()) {
            return null;
        }
        return sourceItem;
    }

    @Override
    public GetRecommendedRestaurantsOutput getRecommendedRestaurants(@NonNull final String reviewId) {
        log.info("Searching similar restaurants for reviewId: {}", reviewId);

        final Map<String, AttributeValue> sourceItem = validateSearch(reviewId);
        if (sourceItem == null) {
            return new GetRecommendedRestaurantsOutput(List.of());
        }

        final GetRecommendedRestaurantsOutput cached = readFreshRecommendations(sourceItem); //check cache first
        if (cached != null) {
            return cached;
        }

        if (!tryIncrementVectorOps()) { //check hit capacity counter
            return new GetRecommendedRestaurantsOutput(List.of());
        }

        final String sourceRestaurantId = getStringAttribute(sourceItem, RESTAURANT_ID_KEY);
        final AttributeValue embeddingAttr = sourceItem.get(BODY_EMBEDDING_KEY);
       
        final SearchVectorsResponse searchResponse = dynamoDb.searchVectors(SearchVectorsRequest.builder() //call search
                .tableName(RANKINGS_TABLE_NAME)
                .indexName(REVIEW_BODY_EMBEDDING_INDEX)
                .searchVector(embeddingAttr.l())
                .topK(SEARCH_VECTORS_TOP_K)
                .projectionExpression("restaurantId, score, tags, title")
                .build());

        final GetRecommendedRestaurantsOutput output =
                pickRecommendedRestaurantIds(sourceItem, sourceRestaurantId, searchResponse); //filter dedup restaurantId's with common tags
        if (!output.getRestaurantIds().isEmpty()) {
            storeRecommendedRestaurants(reviewId, output.getRestaurantIds()); //store in cache
        }
        return output;
    }

    /** Cached 3 Place IDs if recommendedAt is within 30 days. Otherwise null. */
    private GetRecommendedRestaurantsOutput readFreshRecommendations(Map<String, AttributeValue> sourceItem) {
        final String recommendedAt = getStringAttribute(sourceItem, RECOMMENDED_AT_KEY);
        final List<String> placeIds = getStringListAttribute(sourceItem, RECOMMENDED_PLACE_IDS_KEY);
        if (recommendedAt == null || placeIds == null || placeIds.isEmpty()) {
            return null;
        }
        try {
            final Instant cachedAt = Instant.parse(recommendedAt);
            if (cachedAt.isBefore(Instant.now().minus(Duration.ofDays(RECOMMENDATION_CACHE_DAYS)))) {
                return null;
            }
        } catch (DateTimeParseException e) {
            return null;
        }
        return new GetRecommendedRestaurantsOutput(placeIds);
    }

    private void storeRecommendedRestaurants(String reviewId, List<String> restaurantIds) {
        final String[] keyParts = toReviewKeyParts(reviewId);
        final List<AttributeValue> placeIds = restaurantIds.stream()
                .map(id -> AttributeValue.builder().s(id).build())
                .collect(Collectors.toList());
        dynamoDb.updateItem(UpdateItemRequest.builder()
                .tableName(RANKINGS_TABLE_NAME)
                .key(Map.of(
                        RESTAURANT_ID_KEY, AttributeValue.builder().s(keyParts[0]).build(),
                        IDENTIFIER_KEY, AttributeValue.builder().s(keyParts[1]).build()
                ))
                .updateExpression("SET #ids = :ids, #at = :at")
                .expressionAttributeNames(Map.of(
                        "#ids", RECOMMENDED_PLACE_IDS_KEY,
                        "#at", RECOMMENDED_AT_KEY
                ))
                .expressionAttributeValues(Map.of(
                        ":ids", AttributeValue.builder().l(placeIds).build(),
                        ":at", AttributeValue.builder().s(Instant.now().toString()).build()
                ))
                .build());
    }

    /** Rerank SearchVectors hits by shared tags, drop the source restaurant, keep 3 Place IDs. */
    private GetRecommendedRestaurantsOutput pickRecommendedRestaurantIds(
            Map<String, AttributeValue> sourceItem,
            String sourceRestaurantId,
            SearchVectorsResponse searchResponse
    ) {
        final Set<String> sourceTags = new HashSet<>();
        final List<String> sourceTagList = getStringListAttribute(sourceItem, TAGS_KEY);
        if (sourceTagList != null) {
            sourceTags.addAll(sourceTagList);
        }

        final List<SearchResultItem> ranked = searchResponse.searchResults() == null
                ? new ArrayList<>()
                : new ArrayList<>(searchResponse.searchResults());
        ranked.sort(Comparator.comparingInt((SearchResultItem hit) ->
                -sharedTagCount(sourceTags, hit.item() == null
                        ? null
                        : getStringListAttribute(hit.item(), TAGS_KEY))));

        final LinkedHashSet<String> restaurantIds = new LinkedHashSet<>();
        for (SearchResultItem hit : ranked) {
            if (hit.item() == null) {
                continue;
            }
            final String restaurantId = getStringAttribute(hit.item(), RESTAURANT_ID_KEY);
            if (restaurantId == null || restaurantId.equals(sourceRestaurantId)) {
                continue;
            }
            restaurantIds.add(restaurantId);
            if (restaurantIds.size() == RECOMMENDED_RESTAURANT_LIMIT) {
                break;
            }
        }

        return new GetRecommendedRestaurantsOutput(new ArrayList<>(restaurantIds));
    }

    private static int sharedTagCount(Set<String> sourceTags, List<String> hitTags) {
        if (sourceTags.isEmpty() || hitTags == null || hitTags.isEmpty()) {
            return 0;
        }
        int shared = 0;
        for (String tag : hitTags) {
            if (sourceTags.contains(tag)) {
                shared++;
            }
        }
        return shared;
    }

    /**
     * Combines an optional base filter expression with an optional tag filter.
     * Returns null when neither is present so DynamoDB skips the filter clause entirely.
     * Untagged reviews are naturally excluded by contains() when a tag filter is active.
     */
    private String buildFilterExpression(Optional<String> baseFilter, ReviewFilter filter, Map<String, String> exprAttrNames, Map<String, AttributeValue> exprAttrValues) {
        final String tag = filter.tag();
        if (tag == null || tag.isEmpty()) {
            return baseFilter.orElse(null);
        }
        exprAttrNames.put("#tags", TAGS_KEY);
        exprAttrValues.put(":tag", AttributeValue.builder().s(tag).build());
        final String tagFilter = "contains(#tags, :tag)";
        return baseFilter.map(base -> base + " AND " + tagFilter).orElse(tagFilter);
    }

    @Override
    public GetAggregateReviewInformationOutput getAggregateReviewInformationForRestaurants(
            @NonNull final List<String> restaurantIds,
            @NonNull final AggregateReviewFilter aggregateReviewFilter
    ) {
        log.info("Getting aggregate review information for {} restaurants", restaurantIds.size());

        Map<String, AggregateReviewInformation> restaurantIdToAggregateReviewInformation = new HashMap<>();

        // Build keys for batch get - each key is (restaurantId, "AGGREGATE")
        List<Map<String, AttributeValue>> keys = restaurantIds.stream()
                .map(restaurantId -> Map.of(
                        RESTAURANT_ID_KEY, AttributeValue.builder().s(restaurantId).build(),
                        IDENTIFIER_KEY, AttributeValue.builder().s(AGGREGATE_IDENTIFIER).build()
                ))
                .collect(Collectors.toList());

        // BatchGetItem has a limit of 100 items per request. The likely use case for this is only for 1-10 restaurants,
        // but batching causes 1 call per 100 restaurants instead of N calls per N restaurants from using GetItem in a loop.
        int batchSize = 100;
        for (int i = 0; i < keys.size(); i += batchSize) {
            List<Map<String, AttributeValue>> batchKeys = keys.subList(i, Math.min(i + batchSize, keys.size()));

            KeysAndAttributes keysAndAttributes = KeysAndAttributes.builder()
                    .keys(batchKeys)
                    .build();

            BatchGetItemRequest batchRequest = BatchGetItemRequest.builder()
                    .requestItems(Map.of(RANKINGS_TABLE_NAME, keysAndAttributes))
                    .build();

            BatchGetItemResponse batchResponse = dynamoDb.batchGetItem(batchRequest);
            List<Map<String, AttributeValue>> items = batchResponse.responses().get(RANKINGS_TABLE_NAME);

            if (items != null) {
                for (Map<String, AttributeValue> item : items) {
                    String restaurantId = item.get(RESTAURANT_ID_KEY).s();

                    final Float averageScore;
                    if (aggregateReviewFilter.getIncludeRating()) {
                        double avgScore = Double.parseDouble(item.get(AVERAGE_SCORE_KEY).n());
                        averageScore = BigDecimal.valueOf(avgScore)
                                .setScale(1, RoundingMode.DOWN)
                                .floatValue();
                    } else {
                        averageScore = null;
                    }

                    restaurantIdToAggregateReviewInformation.put(
                            restaurantId,
                            new AggregateReviewInformation(restaurantId, averageScore)
                    );
                }
            }
        }

        return new GetAggregateReviewInformationOutput(restaurantIdToAggregateReviewInformation);
    }

    /**
     * Creates a new review in the database and also performs aggregation logic to add a new or update an existing
     * aggregate row.
     *
     * @param review
     * @return the Review object that was created.
     */
    @Override
    public Review addNewReview(@NonNull final Review review) {
        final String restaurantId = review.getRestaurantId();

        log.info("Adding new review for restaurantId: {} and accountId: {}",
                restaurantId, review.getAccountId());

        final String identifier = REVIEW_IDENTIFIER_PREFIX + review.getAccountId();

        final Map<String, AttributeValue> reviewItem = new HashMap<>();
        reviewItem.put(RESTAURANT_ID_KEY, AttributeValue.builder().s(restaurantId).build());
        reviewItem.put(IDENTIFIER_KEY, AttributeValue.builder().s(identifier).build());
        reviewItem.put(SCORE_KEY, AttributeValue.builder().n(review.getScore().toString()).build());
        reviewItem.put(TITLE_KEY, AttributeValue.builder().s(review.getTitle()).build());
        reviewItem.put(BODY_KEY, AttributeValue.builder().s(review.getBody()).build());
        reviewItem.put(IS_REVIEW_KEY, AttributeValue.builder().s(IS_REVIEW_VALUE).build());
        reviewItem.put(REACTION_COUNTS_KEY, zeroReactionCountsAttribute());

        if (review.getIsoDateTime() != null) {
            reviewItem.put(ISO_DATE_TIME, AttributeValue.builder().s(review.getIsoDateTime()).build());
        }
        if (review.getAccountId() != null) {
            reviewItem.put(ACCOUNT_ID_KEY, AttributeValue.builder().s(review.getAccountId()).build());
        }
        if (review.getTags() != null && !review.getTags().isEmpty()) {
            final List<AttributeValue> tagValues = review.getTags().stream()
                    .map(t -> AttributeValue.builder().s(t).build())
                    .collect(Collectors.toList());
            reviewItem.put(TAGS_KEY, AttributeValue.builder().l(tagValues).build());
        }

        // Use transactional write with optimistic locking retries
        addReviewWithTransactionalAggregate(restaurantId, reviewItem, review.getScore());
        if (review.getScore() >= EMBED_MIN_SCORE
                && reviewValidator.validateBodyLength(review)
                && tryIncrementVectorOps()) {
            toBodyEmbedding(restaurantId, identifier, review);
        }

        // Return the review with the generated reviewId
        final String reviewId = toPublicReviewId(review.getRestaurantId(), identifier);
        return Review.builder()
                .reviewId(reviewId)
                .restaurantId(review.getRestaurantId())
                .score(review.getScore())
                .title(review.getTitle())
                .body(review.getBody())
                .isoDateTime(review.getIsoDateTime())
                .accountId(review.getAccountId())
                .tags(review.getTags())
                .build();
    }

    /**
     * ADD 1 on VECTOR_OPS / YYYY-MM if count is still under 1000.
     * Creates the month row on first embed. Cap hit or Dynamo error → skip Titan.
     */
    private boolean tryIncrementVectorOps() {
        final String month = YearMonth.now(ZoneOffset.UTC).toString();
        try {
            dynamoDb.updateItem(UpdateItemRequest.builder()
                    .tableName(RANKINGS_TABLE_NAME)
                    .key(Map.of(
                            RESTAURANT_ID_KEY, AttributeValue.builder().s(VECTOR_OPS_PK).build(),
                            IDENTIFIER_KEY, AttributeValue.builder().s(month).build()
                    ))
                    .updateExpression("ADD #c :one")
                    .conditionExpression("attribute_not_exists(#c) OR #c < :cap")
                    .expressionAttributeNames(Map.of("#c", VECTOR_OPS_COUNT_KEY))
                    .expressionAttributeValues(Map.of(
                            ":one", AttributeValue.builder().n("1").build(),
                            ":cap", AttributeValue.builder().n(Integer.toString(VECTOR_OPS_MONTHLY_CAP)).build()
                    ))
                    .build());
            return true;
        } catch (ConditionalCheckFailedException e) {
            log.info("Vector ops monthly cap reached for {}", month);
            return false;
        } catch (Exception e) {
            log.error("Failed to increment vector ops counter for {}", month, e);
            return false;
        }
    }

    /**
     * Titan embed on the already-saved REVIEW item. Skip if score &lt; 7 or body too short.
     * Failure here must not fail the POST — the review row already exists.
     */
    private void toBodyEmbedding(final String restaurantId, final String identifier, final Review review) {
        if (bedrockRuntime == null) {
            return;
        }

        try {
            final List<AttributeValue> embedding = invokeTitanEmbedding(buildEmbedInputText(review));
            dynamoDb.updateItem(UpdateItemRequest.builder()
                    .tableName(RANKINGS_TABLE_NAME)
                    .key(Map.of(
                            RESTAURANT_ID_KEY, AttributeValue.builder().s(restaurantId).build(),
                            IDENTIFIER_KEY, AttributeValue.builder().s(identifier).build()
                    ))
                    .updateExpression("SET #be = :v")
                    .expressionAttributeNames(Map.of("#be", BODY_EMBEDDING_KEY))
                    .expressionAttributeValues(Map.of(
                            ":v", AttributeValue.builder().l(embedding).build()
                    ))
                    .build());
        } catch (Exception e) {
            log.error("Failed to store body embedding for restaurantId: {} identifier: {}",
                    restaurantId, identifier, e);
        }
    }

    private static String buildEmbedInputText(final Review review) {
        final String title = review.getTitle() == null ? "" : review.getTitle();
        final String body = review.getBody() == null ? "" : review.getBody();
        final String trimmedBody = body.length() > TITAN_EMBED_BODY_CHAR_LIMIT
                ? body.substring(0, TITAN_EMBED_BODY_CHAR_LIMIT)
                : body;
        return (title + " " + trimmedBody).trim();
    }

    private List<AttributeValue> invokeTitanEmbedding(final String inputText) {
        final JsonObject payload = new JsonObject();
        payload.addProperty("inputText", inputText);
        payload.addProperty("dimensions", TITAN_EMBED_DIMENSIONS);
        payload.addProperty("normalize", true);

        final InvokeModelResponse response = bedrockRuntime.invokeModel(InvokeModelRequest.builder()
                .modelId(TITAN_EMBED_MODEL_ID)
                .contentType("application/json")
                .accept("application/json")
                .body(SdkBytes.fromUtf8String(gson.toJson(payload)))
                .build());

        final JsonObject bodyJson = gson.fromJson(response.body().asUtf8String(), JsonObject.class);
        final JsonArray embedding = bodyJson.getAsJsonArray("embedding");
        final List<AttributeValue> values = new ArrayList<>();
        embedding.forEach(element ->
                values.add(AttributeValue.builder().n(Double.toString(element.getAsDouble())).build()));
        return values;
    }

    private static AttributeValue zeroReactionCountsAttribute() {
        return AttributeValue.builder()
                .m(Map.of(
                        THUMBS_UP_KEY, AttributeValue.builder().n("0").build(),
                        THUMBS_DOWN_KEY, AttributeValue.builder().n("0").build(),
                        HEART_KEY, AttributeValue.builder().n("0").build()
                ))
                .build();
    }

    private Map<String, AttributeValue> getRestaurantAggregate(String restaurantId) {
        final Map<String, AttributeValue> rankingsTablePrimaryKey = Map.of(
                RESTAURANT_ID_KEY, AttributeValue.builder().s(restaurantId).build(),
                IDENTIFIER_KEY, AttributeValue.builder().s(AGGREGATE_IDENTIFIER).build()
        );

        final GetItemRequest getAggregateRequest = GetItemRequest.builder()
                .tableName(RANKINGS_TABLE_NAME)
                .key(rankingsTablePrimaryKey)
                .build();

        return dynamoDb.getItem(getAggregateRequest).item();
    }

    void handleAggregateUpdateOptimisticLockingConflict(String restaurantId, int attempt, Exception e) {
        log.warn("Transaction conflict for restaurantId: {} on attempt {}/{}, retrying...",
                restaurantId, attempt + 1, MAX_AGGREGATE_UPDATE_RETRIES);

        if (attempt == MAX_AGGREGATE_UPDATE_RETRIES - 1) {
            throw new RuntimeException(
                    "Failed to add/delete review for restaurantId: " + restaurantId +
                            " after " + MAX_AGGREGATE_UPDATE_RETRIES + " attempts due to concurrent modifications", e);
        }

        try {
            Thread.sleep((long) (Math.pow(2, attempt) * 10));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Interrupted during retry backoff", ie);
        }
    }

    /**
     * Atomically writes a review and updates the aggregate using DynamoDB transactions.
     * Uses optimistic locking on the aggregate with retries for concurrent modifications.
     */
    private void addReviewWithTransactionalAggregate(String restaurantId, Map<String, AttributeValue> reviewItem, Double newScore) {
        for (int attempt = 0; attempt < MAX_AGGREGATE_UPDATE_RETRIES; attempt++) {
            try {
                final Map<String, AttributeValue> existingAggregate = getRestaurantAggregate(restaurantId);

                // Build the review Put
                final Put reviewPut = Put.builder()
                        .tableName(RANKINGS_TABLE_NAME)
                        .item(reviewItem)
                        .build();

                // Build the aggregate Put with condition
                final Put aggregatePut;
                if (existingAggregate == null || existingAggregate.isEmpty()) {
                    // First review for this restaurant
                    AggregateRanking aggregateRanking = AggregateRanking.forFirstReview(restaurantId, newScore);
                    aggregatePut = Put.builder()
                            .tableName(RANKINGS_TABLE_NAME)
                            .item(aggregateRanking.toMap())
                            .conditionExpression("attribute_not_exists(#pk)")
                            .expressionAttributeNames(Map.of("#pk", RESTAURANT_ID_KEY))
                            .build();
                    log.info("Creating new aggregate for restaurantId: {}", restaurantId);
                } else {
                    // Update existing aggregate
                    AggregateRanking existingAggregateRanking = AggregateRanking.fromMap(existingAggregate);
                    AggregateRanking newAggregateRanking = existingAggregateRanking.withNewReview(newScore);
                    aggregatePut = Put.builder()
                            .tableName(RANKINGS_TABLE_NAME)
                            .item(newAggregateRanking.toMap())
                            .conditionExpression("#reviewCount = :expectedCount")
                            .expressionAttributeNames(Map.of("#reviewCount", REVIEW_COUNT_KEY))
                            .expressionAttributeValues(Map.of(
                                    ":expectedCount", AttributeValue.builder()
                                            .n(String.valueOf(existingAggregateRanking.getReviewCount()))
                                            .build()
                            ))
                            .build();
                    log.info("Updating aggregate for restaurantId: {} (reviewCount: {} -> {})",
                            restaurantId, existingAggregateRanking.getReviewCount(), newAggregateRanking.getReviewCount());
                }

                // Execute transaction - both writes succeed or both fail
                TransactWriteItemsRequest transactRequest = TransactWriteItemsRequest.builder()
                        .transactItems(
                                TransactWriteItem.builder().put(reviewPut).build(),
                                TransactWriteItem.builder().put(aggregatePut).build()
                        )
                        .build();

                dynamoDb.transactWriteItems(transactRequest);
                log.info("Successfully added review and updated aggregate for restaurantId: {}", restaurantId);
                return;

            } catch (TransactionCanceledException e) {
                handleAggregateUpdateOptimisticLockingConflict(restaurantId, attempt, e);
            }
        }
    }

    // TODO(FRY-114): Once we standardize the Review model, we can refactor this API to require a restaurantId and an
    // accountId instead.
    @Override
    public boolean deleteUserReview(@NonNull final DeleteReviewRequest delReviewRequest) {
        String reviewId = delReviewRequest.reviewId();

        final String[] keyParts = toReviewKeyParts(reviewId);
        String restaurantId = keyParts[0];
        String identifier = keyParts[1];

        // First, get the review to find its score (needed for aggregate update)
        final Map<String, AttributeValue> reviewKey = Map.of(
                RESTAURANT_ID_KEY, AttributeValue.builder().s(restaurantId).build(),
                IDENTIFIER_KEY, AttributeValue.builder().s(identifier).build()
        );

        final GetItemRequest getReviewRequest = GetItemRequest.builder()
                .tableName(RANKINGS_TABLE_NAME)
                .key(reviewKey)
                .build();

        final GetItemResponse reviewResponse = dynamoDb.getItem(getReviewRequest);
        final Map<String, AttributeValue> existingReview = reviewResponse.item();

        if (existingReview == null || existingReview.isEmpty()) {
            log.warn("Review with reviewId: {} does not exist, skipping delete", reviewId);
            return false;
        }

        final Double reviewScore = getDoubleAttribute(existingReview, SCORE_KEY);

        for (int attempt = 0; attempt < MAX_AGGREGATE_UPDATE_RETRIES; attempt++) {
            try {
                List<TransactWriteItem> transactWriteItems = new ArrayList<>();

                final Map<String, AttributeValue> existingAggregate = getRestaurantAggregate(restaurantId);

                if (existingAggregate == null || existingAggregate.isEmpty()) {
                    log.warn("Aggregate for restaurantId: {} does not exist, deleting review without aggregate update", restaurantId);
                    // Just delete the review without updating aggregate
                } else if (reviewScore == null) {
                    log.warn("Review with reviewId: {} has no score, deleting review without aggregate update", reviewId);
                    // Just delete the review without updating aggregate
                } else {
                    AggregateRanking existingAggregateRanking = AggregateRanking.fromMap(existingAggregate);

                    if (existingAggregateRanking.getReviewCount() <= 1) {
                        // Last review in aggregate, delete the aggregate
                        final Delete aggregateDelete = Delete.builder()
                                .tableName(RANKINGS_TABLE_NAME)
                                .key(Map.of(
                                        RESTAURANT_ID_KEY, AttributeValue.builder().s(restaurantId).build(),
                                        IDENTIFIER_KEY, AttributeValue.builder().s(AGGREGATE_IDENTIFIER).build()
                                ))
                                .conditionExpression("#reviewCount = :expectedCount")
                                .expressionAttributeNames(Map.of("#reviewCount", REVIEW_COUNT_KEY))
                                .expressionAttributeValues(Map.of(
                                        ":expectedCount", AttributeValue.builder()
                                                .n(String.valueOf(existingAggregateRanking.getReviewCount()))
                                                .build()
                                ))
                                .build();
                        transactWriteItems.add(TransactWriteItem.builder().delete(aggregateDelete).build());
                    } else {
                        // Update aggregate by removing this review's score
                        AggregateRanking newAggregateRanking = existingAggregateRanking.withoutReview(reviewScore);
                        final Put aggregatePut = Put.builder()
                                .tableName(RANKINGS_TABLE_NAME)
                                .item(newAggregateRanking.toMap())
                                .conditionExpression("#reviewCount = :expectedCount")
                                .expressionAttributeNames(Map.of("#reviewCount", REVIEW_COUNT_KEY))
                                .expressionAttributeValues(Map.of(
                                        ":expectedCount", AttributeValue.builder()
                                                .n(String.valueOf(existingAggregateRanking.getReviewCount()))
                                                .build()
                                ))
                                .build();
                        transactWriteItems.add(TransactWriteItem.builder().put(aggregatePut).build());
                    }
                }

                final Delete reviewDelete = Delete.builder()
                        .tableName(RANKINGS_TABLE_NAME)
                        .key(reviewKey)
                        .conditionExpression("attribute_exists(#pk)")
                        .expressionAttributeNames(Map.of("#pk", RESTAURANT_ID_KEY))
                        .build();
                transactWriteItems.add(TransactWriteItem.builder().delete(reviewDelete).build());

                TransactWriteItemsRequest transactRequest = TransactWriteItemsRequest.builder()
                        .transactItems(transactWriteItems)
                        .build();

                dynamoDb.transactWriteItems(transactRequest);
                log.info("Successfully deleted review and updated aggregate for restaurantId: {}", restaurantId);
                return true;

            } catch (TransactionCanceledException e) {
                handleAggregateUpdateOptimisticLockingConflict(restaurantId, attempt, e);
            }
        }

        // Should not reach here, but return false if all retries exhausted without throwing
        return false;
    }

    /**
     * Adds or removes one reaction for the viewer: updates {@code reactionCounts} on the review row and
     * {@code PutItem} / {@code DeleteItem} on {@link com.fryrank.Constants#REACTIONS_TABLE_NAME}.
     * If the viewer already matches the requested state, returns without writing (idempotent).
     * <p>
     * Uses {@link UpdateItemRequest#conditionExpression()} on {@code reactionCounts} so concurrent updates
     * do not overwrite each other; retries with backoff on {@link ConditionalCheckFailedException}.
     */
    @Override
    public PutReactionResult putReaction(
            @NonNull final String viewerAccountId,
            @NonNull final String reviewId,
            @NonNull final ReactionType reactionType,
            @NonNull final ReactionAction action
    ) {
        ConditionalCheckFailedException lastConflict = null;

        // Retry: another request may have changed reactionCounts between our read and write (optimistic lock miss).
        for (int attempt = 0; attempt < MAX_PUT_REACTION_RETRIES; attempt++) {
            try {
                return putReactionOnce(viewerAccountId, reviewId, reactionType, action);
            } catch (ConditionalCheckFailedException e) {
                lastConflict = e;
                log.warn("putReaction optimistic lock failed for review {} (attempt {}/{})",
                        reviewId, attempt + 1, MAX_PUT_REACTION_RETRIES);
                if (attempt < MAX_PUT_REACTION_RETRIES - 1) {
                    try {
                        // Exponential backoff before re-reading the item and trying again.
                        Thread.sleep((long) (Math.pow(2, attempt) * 10L));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("Interrupted during put reaction retry", ie);
                    }
                }
            }
        }
        throw new IllegalStateException(
                "Could not update reactionCounts for review " + reviewId + " after concurrent modifications",
                lastConflict);
    }

    private PutReactionResult putReactionOnce(
            @NonNull final String viewerAccountId,
            @NonNull final String reviewId,
            @NonNull final ReactionType reactionType,
            @NonNull final ReactionAction action
    ) {
        final String[] rk = toReviewKeyParts(reviewId);
        final Map<String, AttributeValue> reviewKey = Map.of(
                RESTAURANT_ID_KEY, AttributeValue.builder().s(rk[0]).build(),
                IDENTIFIER_KEY, AttributeValue.builder().s(rk[1]).build()
        );
        final Map<String, AttributeValue> reviewItem = getReviewItemOrThrow(reviewKey, reviewId);
        final ReactionCounts counts = mapReactionCountsOrZero(reviewItem);

        final Map<String, AttributeValue> reactionKey = buildReactionKey(viewerAccountId, reviewId);
        final MyReactions previousReactions = loadViewerMyReactions(reactionKey);//up, down up

        final boolean requestedOn = action == ReactionAction.ADD;
        if (reactionFlag(previousReactions, reactionType) == requestedOn) {
            return new PutReactionResult(reviewId, counts, previousReactions);
        }

        final ReactionCountsSnapshot snapshot = ReactionCountsSnapshot.from(reviewItem, counts);
        applyActionToPublicCounts(counts, reactionType, action);
        final MyReactions next = setReactionFlag(previousReactions, reactionType, requestedOn);

        updateReviewReactionCounts(reviewKey, counts, snapshot);
        syncViewerReactionRow(reactionKey, viewerAccountId, reviewId, next);

        return new PutReactionResult(reviewId, counts, next);
    }

    private Map<String, AttributeValue> buildReactionKey(String viewerAccountId, String reviewId) {
        return Map.of(
                VIEWER_ACCOUNT_ID_KEY, AttributeValue.builder().s(viewerAccountId).build(),
                REVIEW_ID_KEY, AttributeValue.builder().s(reviewId).build()
        );
    }

    private Map<String, AttributeValue> getReviewItemOrThrow(
            Map<String, AttributeValue> reviewKey,
            String reviewId
    ) {
        final Map<String, AttributeValue> reviewItem = dynamoDb.getItem(
                GetItemRequest.builder().tableName(RANKINGS_TABLE_NAME).key(reviewKey).build()
        ).item();
        if (reviewItem == null || reviewItem.isEmpty()) {
            throw new NotFoundException("Review not found: " + reviewId);
        }
        return reviewItem;
    }

    private MyReactions loadViewerMyReactions(Map<String, AttributeValue> reactionKey) {
        final Map<String, AttributeValue> existingReaction = dynamoDb.getItem(
                GetItemRequest.builder().tableName(REACTIONS_TABLE_NAME).key(reactionKey).build()
        ).item();
        if (existingReaction == null || existingReaction.isEmpty()) {
            return MyReactions.none();
        }
        return mapItemToReactions(existingReaction);
    }

    /**
     * Public totals on the review row before applying this toggle (used for optimistic locking).
     */
    private record ReactionCountsSnapshot(
            int thumbsUp,
            int thumbsDown,
            int heart,
            boolean reactionCountsMissingOnItem
    ) {
        static ReactionCountsSnapshot from(Map<String, AttributeValue> reviewItem, ReactionCounts counts) {
            return new ReactionCountsSnapshot(
                    counts.getThumbsUp(),
                    counts.getThumbsDown(),
                    counts.getHeart(),
                    !reviewItem.containsKey(REACTION_COUNTS_KEY)
            );
        }

        boolean wasAllZeros() {
            return thumbsUp == 0 && thumbsDown == 0 && heart == 0;
        }
    }

    private void updateReviewReactionCounts(
            Map<String, AttributeValue> reviewKey,
            ReactionCounts updatedCounts,
            ReactionCountsSnapshot snapshot
    ) {
        final Map<String, AttributeValue> updateValues = new HashMap<>();
        updateValues.put(":rc", reactionCountsToAttribute(updatedCounts));

        final UpdateItemRequest.Builder updateBuilder = UpdateItemRequest.builder()
                .tableName(RANKINGS_TABLE_NAME)
                .key(reviewKey)
                .updateExpression("SET reactionCounts = :rc");

        if (snapshot.reactionCountsMissingOnItem() && snapshot.wasAllZeros()) {
            updateBuilder.conditionExpression("attribute_not_exists(reactionCounts)");
        } else {
            updateValues.put(":etu", AttributeValue.builder().n(String.valueOf(snapshot.thumbsUp())).build());
            updateValues.put(":etd", AttributeValue.builder().n(String.valueOf(snapshot.thumbsDown())).build());
            updateValues.put(":eh", AttributeValue.builder().n(String.valueOf(snapshot.heart())).build());
            updateBuilder
                    .conditionExpression(
                            "reactionCounts.#tu = :etu AND reactionCounts.#td = :etd AND reactionCounts.#h = :eh")
                    .expressionAttributeNames(Map.of(
                            "#tu", THUMBS_UP_KEY,
                            "#td", THUMBS_DOWN_KEY,
                            "#h", HEART_KEY));
        }

        updateBuilder.expressionAttributeValues(updateValues);
        dynamoDb.updateItem(updateBuilder.build());
    }

    /** Per-viewer reaction row; rankings update must succeed before this runs. */
    private void syncViewerReactionRow(
            Map<String, AttributeValue> reactionKey,
            String viewerAccountId,
            String reviewId,
            MyReactions next
    ) {
        if (isAllReactionsOff(next)) {
            dynamoDb.deleteItem(DeleteItemRequest.builder()
                    .tableName(REACTIONS_TABLE_NAME)
                    .key(reactionKey)
                    .build());
            return;
        }
        final Map<String, AttributeValue> reactionRow = Map.of(
                VIEWER_ACCOUNT_ID_KEY, AttributeValue.builder().s(viewerAccountId).build(),
                REVIEW_ID_KEY, AttributeValue.builder().s(reviewId).build(),
                THUMBS_UP_KEY, AttributeValue.builder().bool(next.isThumbsUp()).build(),
                THUMBS_DOWN_KEY, AttributeValue.builder().bool(next.isThumbsDown()).build(),
                HEART_KEY, AttributeValue.builder().bool(next.isHeart()).build()
        );
        dynamoDb.putItem(PutItemRequest.builder()
                .tableName(REACTIONS_TABLE_NAME)
                .item(reactionRow)
                .build());
    }

    /**
     * Public review id exposed in API responses: {@code restaurantId:accountId}.
     */
    private static String toPublicReviewId(String restaurantId, String identifier) {
        final String accountId = identifier.startsWith(REVIEW_IDENTIFIER_PREFIX)
                ? identifier.substring(REVIEW_IDENTIFIER_PREFIX.length())
                : identifier;
        return restaurantId + ":" + accountId;
    }

    /**
     * Parses a public review id into DynamoDB key parts: {@code [restaurantId, REVIEW:accountId]}.
     * Accepts both {@code restaurantId:accountId} and legacy {@code restaurantId:REVIEW:accountId}.
     */
    private static String[] toReviewKeyParts(String reviewId) {
        final int idx = reviewId.indexOf(':');
        if (idx <= 0 || idx >= reviewId.length() - 1) {
            throw new IllegalArgumentException("Invalid reviewId: " + reviewId);
        }
        final String restaurantId = reviewId.substring(0, idx);
        final String suffix = reviewId.substring(idx + 1);
        final String identifier = suffix.startsWith(REVIEW_IDENTIFIER_PREFIX)
                ? suffix
                : REVIEW_IDENTIFIER_PREFIX + suffix;
        return new String[]{restaurantId, identifier};
    }

    /** Whether the viewer currently has this reaction type turned on. */
    private static boolean reactionFlag(MyReactions r, ReactionType type) {
        return switch (type) {
            case THUMBS_UP -> r.isThumbsUp();
            case THUMBS_DOWN -> r.isThumbsDown();
            case HEART -> r.isHeart();
        };
    }

    private static MyReactions setReactionFlag(MyReactions r, ReactionType type, boolean value) {
        return MyReactions.builder()
                .thumbsUp(type == ReactionType.THUMBS_UP ? value : r.isThumbsUp())
                .thumbsDown(type == ReactionType.THUMBS_DOWN ? value : r.isThumbsDown())
                .heart(type == ReactionType.HEART ? value : r.isHeart())
                .build();
    }

    /** Adjusts public totals for the review row: ADD increments, REMOVE decrements (call only when viewer state changes). */
    private static void applyActionToPublicCounts(ReactionCounts counts, ReactionType type, ReactionAction action) {
        switch (action) {
            case ADD -> {
                switch (type) {
                    case THUMBS_UP -> counts.setThumbsUp(counts.getThumbsUp() + 1);
                    case THUMBS_DOWN -> counts.setThumbsDown(counts.getThumbsDown() + 1);
                    case HEART -> counts.setHeart(counts.getHeart() + 1);
                }
            }
            case REMOVE -> {
                switch (type) {
                    case THUMBS_UP -> counts.setThumbsUp(Math.max(0, counts.getThumbsUp() - 1));
                    case THUMBS_DOWN -> counts.setThumbsDown(Math.max(0, counts.getThumbsDown() - 1));
                    case HEART -> counts.setHeart(Math.max(0, counts.getHeart() - 1));
                }
            }
        }
    }

    private static boolean isAllReactionsOff(MyReactions r) {
        return !r.isThumbsUp() && !r.isThumbsDown() && !r.isHeart();
    }

    private static AttributeValue reactionCountsToAttribute(ReactionCounts c) {
        return AttributeValue.builder()
                .m(Map.of(
                        THUMBS_UP_KEY, AttributeValue.builder().n(String.valueOf(c.getThumbsUp())).build(),
                        THUMBS_DOWN_KEY, AttributeValue.builder().n(String.valueOf(c.getThumbsDown())).build(),
                        HEART_KEY, AttributeValue.builder().n(String.valueOf(c.getHeart())).build()
                ))
                .build();
    }

    /**
     * Maps DynamoDB items to Review objects with batched user metadata fetching.
     */
    private GetAllReviewsOutput mapItemsToReviewsWithUserMetadata(List<Map<String, AttributeValue>> items, String nextCursor) {
        final List<String> accountIds = items.parallelStream()
                .map(item -> getStringAttribute(item, ACCOUNT_ID_KEY))
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());

        final Map<String, PublicUserMetadata> userMetadataMap = batchFetchUserMetadata(accountIds);

        final List<Review> reviews = items.parallelStream()
                .map(item -> mapItemToReview(item, userMetadataMap))
                .collect(Collectors.toList());

        return new GetAllReviewsOutput(reviews, nextCursor);
    }

    /**
     * Batch-gets reaction rows for this viewer for the given reviews (simple prototype; chunks of 100).
     */
    private Map<String, MyReactions> batchGetReactionsForViewer(String viewerAccountId, List<Review> reviews) {
        final List<String> reviewIds = reviews.parallelStream().map(Review::getReviewId).collect(Collectors.toList());
        if (reviewIds.isEmpty()) {
            return Map.of();
        }
        final Map<String, MyReactions> out = new HashMap<>();
        final int batchSize = 100;
        for (int i = 0; i < reviewIds.size(); i += batchSize) {
            final List<String> batch = reviewIds.subList(i, Math.min(i + batchSize, reviewIds.size()));
            final List<Map<String, AttributeValue>> keys = batch.stream()
                    .map(rid -> Map.of(
                            VIEWER_ACCOUNT_ID_KEY, AttributeValue.builder().s(viewerAccountId).build(),
                            REVIEW_ID_KEY, AttributeValue.builder().s(rid).build()
                    ))
                    .collect(Collectors.toList());

            final BatchGetItemRequest req = BatchGetItemRequest.builder()
                    .requestItems(Map.of(REACTIONS_TABLE_NAME, KeysAndAttributes.builder().keys(keys).build()))
                    .build();
            final BatchGetItemResponse resp = dynamoDb.batchGetItem(req);
            final List<Map<String, AttributeValue>> items = resp.responses().get(REACTIONS_TABLE_NAME);
            if (items != null) {
                for (Map<String, AttributeValue> item : items) {
                    final String rid = item.get(REVIEW_ID_KEY).s();
                    out.put(rid, mapItemToReactions(item));
                }
            }
        }
        return out;
    }

    private static MyReactions mapItemToReactions(Map<String, AttributeValue> item) {
        return MyReactions.builder()
                .thumbsUp(boolAttr(item, THUMBS_UP_KEY))
                .thumbsDown(boolAttr(item, THUMBS_DOWN_KEY))
                .heart(boolAttr(item, HEART_KEY))
                .build();
    }

    private static boolean boolAttr(Map<String, AttributeValue> item, String key) {
        final AttributeValue v = item.get(key);
        return v != null && Boolean.TRUE.equals(v.bool());
    }

    /**
     * Maps a DynamoDB item to a Review object using pre-fetched user metadata.
     */
    private Review mapItemToReview(Map<String, AttributeValue> item, Map<String, PublicUserMetadata> userMetadataMap) {
        final String accountId = getStringAttribute(item, ACCOUNT_ID_KEY);
        final String restaurantId = getStringAttribute(item, RESTAURANT_ID_KEY);
        final String identifierValue = Objects.requireNonNull(getStringAttribute(item, IDENTIFIER_KEY));

        final PublicUserMetadata userMetadata = accountId != null ? userMetadataMap.get(accountId) : null;

        final String reviewId = toPublicReviewId(restaurantId, identifierValue);

        assert restaurantId != null;
        return Review.builder()
                .reviewId(reviewId)
                .restaurantId(restaurantId)
                .score(Objects.requireNonNull(getDoubleAttribute(item, SCORE_KEY)))
                .title(Objects.requireNonNull(getStringAttribute(item, TITLE_KEY)))
                .body(Objects.requireNonNull(getStringAttribute(item, BODY_KEY)))
                .isoDateTime(getStringAttribute(item, ISO_DATE_TIME))
                .accountId(accountId)
                .tags(getStringListAttribute(item, TAGS_KEY))
                .userMetadata(userMetadata)
                .reactionCounts(mapReactionCountsOrZero(item))
                .build();
    }

    private ReactionCounts mapReactionCountsOrZero(Map<String, AttributeValue> item) {
        final AttributeValue rc = item.get(REACTION_COUNTS_KEY);
        if (rc == null || rc.m() == null) {
            return ReactionCounts.zero();
        }
        final Map<String, AttributeValue> reactionCountsByKey = rc.m();
        return ReactionCounts.builder()
                .thumbsUp(intAttr(reactionCountsByKey, THUMBS_UP_KEY))
                .thumbsDown(intAttr(reactionCountsByKey, THUMBS_DOWN_KEY))
                .heart(intAttr(reactionCountsByKey, HEART_KEY))
                .build();
    }

    private static int intAttr(Map<String, AttributeValue> countAttributes, String key) {
        final AttributeValue v = countAttributes.get(key);
        if (v == null || v.n() == null) {
            return 0;
        }
        return (int) Double.parseDouble(v.n());
    }

    /**
     * Batch fetches user metadata for multiple account IDs.
     */
    private Map<String, PublicUserMetadata> batchFetchUserMetadata(List<String> accountIds) {
        if (accountIds.isEmpty()) {
            return Map.of();
        }

        final Map<String, PublicUserMetadata> result = new HashMap<>();

        // BatchGetItem has a limit of 100 items per request
        final int batchSize = 100;
        for (int i = 0; i < accountIds.size(); i += batchSize) {
            final List<String> batchAccountIds = accountIds.subList(i, Math.min(i + batchSize, accountIds.size()));

            final List<Map<String, AttributeValue>> keys = batchAccountIds.stream()
                    .map(accountId -> Map.of(ACCOUNT_ID_KEY, AttributeValue.builder().s(accountId).build()))
                    .collect(Collectors.toList());

            final BatchGetItemRequest batchRequest = BatchGetItemRequest.builder()
                    .requestItems(Map.of(USER_METADATA_TABLE_NAME, KeysAndAttributes.builder().keys(keys).build()))
                    .build();

            final BatchGetItemResponse batchResponse = dynamoDb.batchGetItem(batchRequest);
            final List<Map<String, AttributeValue>> items = batchResponse.responses().get(USER_METADATA_TABLE_NAME);

            if (items != null) {
                for (Map<String, AttributeValue> item : items) {
                    final String accountId = getStringAttribute(item, ACCOUNT_ID_KEY);
                    result.put(accountId, new PublicUserMetadata(
                            accountId,
                            getStringAttribute(item, USERNAME_KEY)
                    ));
                }
            }
        }

        return result;
    }

    private String getStringAttribute(Map<String, AttributeValue> item, String key) {
        AttributeValue attr = item.get(key);
        return (attr != null && attr.s() != null) ? attr.s() : null;
    }

    private Double getDoubleAttribute(Map<String, AttributeValue> item, String key) {
        AttributeValue attr = item.get(key);
        return (attr != null && attr.n() != null) ? Double.parseDouble(attr.n()) : null;
    }

    private List<String> getStringListAttribute(Map<String, AttributeValue> item, String key) {
        AttributeValue attr = item.get(key);
        if (attr == null || !attr.hasL()) {
            return null;
        }
        return attr.l().stream().map(AttributeValue::s).collect(Collectors.toList());
    }
}

