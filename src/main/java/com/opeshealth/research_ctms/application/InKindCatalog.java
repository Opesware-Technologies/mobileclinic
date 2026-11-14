package com.opeshealth.research_ctms.application;

import com.opeshealth.research_ctms.domain.Licensing.InKindCategory;
import com.opeshealth.research_ctms.domain.Licensing.Partner;
import com.opeshealth.research_ctms.domain.Licensing.Product;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reference data (partners and in-kind products with their values in XAF) read from the golden file generated from the TypeScript constants (src/db/__tests__/inKindCatalogGolden.test.ts). */
public class InKindCatalog {
    private final List<Partner> partners;
    private final List<Product> products;

    public InKindCatalog(List<Partner> partners, List<Product> products) {
        this.partners = List.copyOf(partners);
        this.products = List.copyOf(products);
    }

    public static InKindCatalog fromClasspath() {
        try (InputStream in = InKindCatalog.class.getResourceAsStream("/research_ctms/in-kind-catalog.json")) {
            if (in == null) throw new IllegalStateException("in-kind-catalog.json missing");
            JsonNode root = JsonMapper.builder().build().readTree(in);
            List<Partner> ps = root.get("partners").valueStream().map(n -> new Partner(n.get("id").asString(), n.get("name").asString(), n.get("deliveryLeadDays").asInt())).toList();
            List<Product> prods = root.get("products").valueStream().map(n -> new Product(n.get("id").asString(), n.get("partnerId").asString(), n.get("partnerName").asString(), n.get("name").asString(),
                    InKindCategory.fromDb(n.get("category").asString()), n.get("sku").asString(), n.get("unitValueXaf").asLong(), n.get("equivalentRecordVolume").asLong(), n.get("inStock").asBoolean())).toList();
            return new InKindCatalog(ps, prods);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public List<Partner> partners() { return partners; }
    public List<Product> products() { return products; }
    public Optional<Partner> partner(String id) { return partners.stream().filter(p -> p.id().equals(id)).findFirst(); }
    public Optional<Product> product(String id) { return products.stream().filter(p -> p.id().equals(id)).findFirst(); }
}
