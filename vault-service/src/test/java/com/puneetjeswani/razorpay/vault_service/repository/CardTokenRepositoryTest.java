package com.puneetjeswani.razorpay.vault_service.repository;

import com.puneetjeswani.razorpay.vault_service.entity.CardToken;
import org.junit.jupiter.api.Test;
import org.springframework.data.repository.query.parser.Part;
import org.springframework.data.repository.query.parser.PartTree;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardTokenRepositoryTest {

    // Spring builds the query from the method name, so check without a database that it filters
    // on the merchant and that every property exists on CardToken.
    @Test
    void tokenLookupFiltersByMerchant() throws NoSuchMethodException {
        String query = CardTokenRepository.class
                .getMethod("findByTokenAndMerchantAndRevokedAtIsNull", String.class, UUID.class).getName();

        List<String> filters = new PartTree(query, CardToken.class).getParts().stream()
                .map(Part::getProperty).map(Object::toString).toList();

        assertEquals(3, filters.size());
        assertEquals(List.of("CardToken.token", "CardToken.merchant", "CardToken.revokedAt"), filters);
    }
}
