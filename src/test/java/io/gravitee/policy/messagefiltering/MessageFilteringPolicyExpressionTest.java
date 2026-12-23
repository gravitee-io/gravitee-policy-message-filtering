/*
 * Copyright © 2015 The Gravitee team (http://gravitee.io)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.gravitee.policy.messagefiltering;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.gravitee.common.util.TemplatedValueHashMap;
import io.gravitee.el.TemplateEngine;
import io.gravitee.gateway.api.buffer.Buffer;
import io.gravitee.gateway.api.service.Subscription;
import io.gravitee.gateway.reactive.api.context.MessageExecutionContext;
import io.gravitee.gateway.reactive.api.context.MessageResponse;
import io.gravitee.gateway.reactive.api.el.EvaluableMessage;
import io.gravitee.gateway.reactive.api.message.DefaultMessage;
import io.gravitee.gateway.reactive.api.message.Message;
import io.gravitee.policy.messagefiltering.configuration.MessageFilteringPolicyConfiguration;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.observers.TestObserver;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayNameGeneration;
import org.junit.jupiter.api.DisplayNameGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Runs the filters shown in the README with the real template engine.
 *
 * @author GraviteeSource Team
 */
@ExtendWith(MockitoExtension.class)
@DisplayNameGeneration(DisplayNameGenerator.ReplaceUnderscores.class)
class MessageFilteringPolicyExpressionTest {

    private static final String README_FILTER = "{#jsonPath(#message.content, '$.productId') == #subscription.metadata.productId}";
    private static final String README_PROPERTY_FILTER = "{#api.properties['productFilter']}";
    private static final String MATCHING_PRODUCT_ID = "1234";
    private static final String OTHER_PRODUCT_ID = "9999";
    private static final String MESSAGE_ID = MATCHING_PRODUCT_ID;
    private static final String EXPRESSION_TEXT = "{#message.id}";

    @Captor
    private ArgumentCaptor<Function<Message, Maybe<Message>>> messageCaptor;

    @Mock
    private MessageResponse response;

    @Mock
    private MessageExecutionContext ctx;

    private final MessageFilteringPolicyConfiguration configuration = new MessageFilteringPolicyConfiguration();
    private final DefaultMessage message = messageForProduct(MATCHING_PRODUCT_ID);

    @Test
    void should_deliver_message_when_product_matches_subscription_metadata() {
        dropMessageOnEvaluationError();

        applyFilter(README_FILTER, MATCHING_PRODUCT_ID).assertResult(message);
    }

    @Test
    void should_drop_message_when_product_differs_from_subscription_metadata() {
        deliverMessageOnEvaluationError();

        applyFilter(README_FILTER, OTHER_PRODUCT_ID).assertResult();
    }

    @Test
    void should_deliver_message_when_product_matches_with_filter_stored_in_api_property() {
        dropMessageOnEvaluationError();

        applyFilter(README_PROPERTY_FILTER, MATCHING_PRODUCT_ID).assertResult(message);
    }

    @Test
    void should_drop_message_when_product_differs_with_filter_stored_in_api_property() {
        deliverMessageOnEvaluationError();

        applyFilter(README_PROPERTY_FILTER, OTHER_PRODUCT_ID).assertResult();
    }

    @Test
    void should_drop_message_when_subscription_metadata_is_expression_text() {
        deliverMessageOnEvaluationError();

        applyFilter(README_FILTER, EXPRESSION_TEXT).assertResult();
    }

    @Test
    void should_drop_message_when_subscription_metadata_is_expression_text_with_filter_stored_in_api_property() {
        deliverMessageOnEvaluationError();

        applyFilter(README_PROPERTY_FILTER, EXPRESSION_TEXT).assertResult();
    }

    @Test
    void should_deliver_message_when_product_is_the_same_expression_text_as_subscription_metadata() {
        dropMessageOnEvaluationError();
        DefaultMessage expressionTextMessage = messageForProduct(EXPRESSION_TEXT);

        applyFilter(README_FILTER, EXPRESSION_TEXT, expressionTextMessage).assertResult(expressionTextMessage);
    }

    /** A filter that fails to evaluate cannot pass for a filter that matches. */
    private void dropMessageOnEvaluationError() {
        configuration.setFilterMessageOnFilteringError(true);
    }

    /** A filter that fails to evaluate cannot pass for a filter that does not match. */
    private void deliverMessageOnEvaluationError() {
        configuration.setFilterMessageOnFilteringError(false);
    }

    private TestObserver<Message> applyFilter(String filter, String subscribedProductId) {
        return applyFilter(filter, subscribedProductId, message);
    }

    private TestObserver<Message> applyFilter(String filter, String subscribedProductId, Message messageToFilter) {
        TemplateEngine messageEngine = templateEngine(subscribedProductId);
        messageEngine.getTemplateContext().setVariable("message", new EvaluableMessage(messageToFilter));
        when(ctx.getTemplateEngine()).thenReturn(templateEngine(subscribedProductId));
        when(ctx.getTemplateEngine(messageToFilter)).thenReturn(messageEngine);
        when(ctx.response()).thenReturn(response);
        when(response.onMessage(any())).thenReturn(Completable.complete());
        configuration.setFilter(filter);

        new MessageFilteringPolicy(configuration).onMessageResponse(ctx).test().assertComplete();

        verify(response).onMessage(messageCaptor.capture());
        return messageCaptor.getValue().apply(messageToFilter).test();
    }

    private static DefaultMessage messageForProduct(String productId) {
        return DefaultMessage.builder()
            .id(MESSAGE_ID)
            .content(Buffer.buffer("{\"productId\": \"" + productId + "\", \"value\": \"any value\"}"))
            .build();
    }

    private static TemplateEngine templateEngine(String subscribedProductId) {
        Subscription subscription = new Subscription();
        subscription.setMetadata(Map.of("productId", subscribedProductId));
        TemplatedValueHashMap properties = new TemplatedValueHashMap();
        properties.put("productFilter", README_FILTER);

        TemplateEngine templateEngine = TemplateEngine.templateEngine();
        templateEngine.getTemplateContext().setVariable("subscription", subscription);
        templateEngine.getTemplateContext().setVariable("api", Map.of("properties", properties));
        return templateEngine;
    }
}
