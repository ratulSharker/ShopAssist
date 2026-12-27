package org.jugbd.shopassist.shop;

import java.util.List;
import java.util.Locale;

import org.jugbd.shopassist.shop.Model.Product;
import org.springframework.stereotype.Service;

/** Stand-in for the existing Inventory service. Public data, no login needed. */
@Service
public class CatalogService {

    private final List<Product> products = List.of(
            new Product("Sony WH-1000XM5 Headphones", "audio", 38500, 4),
            new Product("JBL Flip 6 Speaker", "audio", 14900, 0),
            new Product("Anker Soundcore Q30 Headphones", "audio", 8900, 12),
            new Product("Xiaomi Smart Band 9", "wearables", 4200, 25),
            new Product("Lenovo ThinkPad E14", "laptops", 98000, 3));

    public List<Product> search(String query) {
        String q = query == null ? "" : query.toLowerCase(Locale.ROOT);
        return products.stream()
                .filter(p -> q.isBlank()
                        || p.name().toLowerCase(Locale.ROOT).contains(q)
                        || p.category().contains(q)
                        || q.contains(p.category()))
                .toList();
    }
}
