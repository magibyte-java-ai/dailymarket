package com.dailymarket.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.catalog.dto.ProductInput;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CsvImportRulesTest {

    static final String HEADER = String.join(",", CsvImportRules.COLUMNS);

    /** The frontend's CSV_SAMPLE: two weighed rows, a fixed-size row and a row with mistakes. */
    static final String SAMPLE = String.join("\n",
            HEADER,
            "pomfret,\"Fresh Pomfret | Ikan Bawal\",新鲜鲳鱼,Ikan Bawal Segar,fish,whole-fish,/img/products/golden-pomfret.png,weight,400,12,,22.80,26.50,15,Local coast,Keep chilled 0–4 °C,1 day,Chilled tray,\"Wild Caught;Non-GMO\",\"Whole Fish;Fillet;Cutlet;Slice\",yes,\"Whole pomfret, cleaned on request.\",Vacuum Pack,Chilli Sauce",
            "flower-crab,Flower Crab | Ketam Bunga,花蟹,Ketam Bunga,shellfish,crabs,/img/products/crab.png,weight,500,10,,19.90,,8,Sabah,Keep chilled 0–4 °C,1 day,Chilled tray,,,no,Sweet flower crabs for curry or steaming.",
            "kampung-eggs,Kampung Eggs (10 pcs),土鸡蛋（10粒）,Telur Kampung (10 biji),chicken,wings-parts,,fixed,,,10 pcs,8.50,,40,Local farm,Room temperature,10 days,Tray,,,yes,Free-range kampung eggs.",
            "broken-row,Mystery Item,,,meat,,,weight,30,25,,0,,-2,,,,,,,,");

    static CsvImportRules.Context ctx(Set<String> existing, boolean update) {
        return new CsvImportRules.Context(
                List.of(new CsvImportRules.Cat("fish", "Fish", List.of(new CsvImportRules.Sub("whole-fish", "Whole Fish"))),
                        new CsvImportRules.Cat("shellfish", "Shellfish", List.of(new CsvImportRules.Sub("crabs", "Crabs"))),
                        new CsvImportRules.Cat("chicken", "Chicken", List.of(new CsvImportRules.Sub("wings-parts", "Wings & Parts")))),
                Map.of("cutting", List.of(new CsvImportRules.Choice("Whole Fish", BigDecimal.ZERO), new CsvImportRules.Choice("Fillet", new BigDecimal("6.00"))),
                        "packaging", List.of(new CsvImportRules.Choice("Vacuum Pack", new BigDecimal("1.50")))),
                existing::contains, update);
    }

    @Test
    void sampleFileGivesThreeProductsAndOneRowWithErrors() {
        CsvImportRules.Analysis a = CsvImportRules.analyse(SAMPLE, ctx(Set.of(), false));
        assertThat(a.fatal()).isNull();
        assertThat(a.rows()).hasSize(4);
        assertThat(a.rows().subList(0, 3)).allMatch(r -> r.product() != null && r.errors().isEmpty());
        CsvImportRules.Row bad = a.rows().get(3);
        assertThat(bad.line()).isEqualTo(5);
        assertThat(bad.product()).isNull();
        assertThat(bad.errors()).singleElement().asString().startsWith("Unknown category “meat”. Use: fish, shellfish, chicken.");
    }

    @Test
    void weighedRowBecomesAProductWithItsOptionsSpecsAndTranslations() {
        ProductInput p = CsvImportRules.analyse(SAMPLE, ctx(Set.of(), false)).rows().getFirst().product();
        assertThat(p.id()).isEqualTo("pomfret");
        assertThat(p.weighed()).isTrue();
        assertThat(p.maxOptions()).isEqualTo(12);
        assertThat(p.variants()).singleElement().satisfies(v -> {
            assertThat(v.grams()).isEqualTo(400);
            assertThat(v.price()).isEqualByComparingTo("22.80");
            assertThat(v.stock()).isEqualTo(15);
        });
        assertThat(p.compareAt()).isEqualByComparingTo("26.50");
        assertThat(p.tags()).containsExactly("Wild Caught", "Non-GMO");
        assertThat(p.specs()).containsEntry("Origin", "Local coast").containsEntry("Shelf life", "1 day");
        assertThat(p.i18n().get("zh").name()).isEqualTo("新鲜鲳鱼");
        assertThat(p.isNew()).isTrue();
        // unknown option names (Cutlet, Slice, Chilli Sauce: not in this library) are skipped
        assertThat(p.optionGroups()).extracting(ProductInput.OptionGroupInput::id).containsExactly("cutting", "packaging");
        assertThat(p.optionGroups().getFirst().choices()).extracting(ProductInput.ChoiceInput::label).containsExactly("Whole Fish", "Fillet");
        assertThat(p.images()).containsExactly("/img/products/golden-pomfret.png");
    }

    @Test
    void fixedRowUsesTheSizeLabel() {
        ProductInput p = CsvImportRules.analyse(SAMPLE, ctx(Set.of(), false)).rows().get(2).product();
        assertThat(p.weighed()).isFalse();
        assertThat(p.variants()).singleElement().satisfies(v -> {
            assertThat(v.id()).isEqualTo("10-pcs");
            assertThat(v.label()).isEqualTo("10 pcs");
            assertThat(v.grams()).isNull();
        });
    }

    @Test
    void sizeMistakesUseThePrototypeMessages() {
        String csv = HEADER + "\nx-fish,Xy,,,fish,whole-fish,,weight,30,25,,0,,-2\nfixed-one,Fixed one,,,Fish,Whole Fish,,fixed,,,,5,6,1.5";
        List<CsvImportRules.Row> rows = CsvImportRules.analyse(csv, ctx(Set.of(), false)).rows();
        assertThat(rows.get(0).errors()).containsExactly("Name is required (3+ characters).", "Starting weight must be 50–10,000 g in 50 g steps.",
                "Price must be more than 0.", "Stock must be a whole number (0 or more).", "Options must be 1–20.");
        assertThat(rows.get(1).errors()).containsExactly("label is required.", "stock must be a whole number.");
    }

    @Test
    void existingIdsNeedUpdateExistingAndDuplicatesAreRefused() {
        String csv = HEADER + "\npomfret,Fresh Pomfret,,,fish,whole-fish,,weight,400,12,,22.80,,15\npomfret,Pomfret again,,,fish,whole-fish,,weight,400,12,,22.80,,15";
        List<CsvImportRules.Row> rows = CsvImportRules.analyse(csv, ctx(Set.of("pomfret"), false)).rows();
        assertThat(rows.get(0).errors()).containsExactly("ID “pomfret” already exists (tick “update existing” to overwrite).");
        assertThat(rows.get(1).errors()).contains("Duplicate ID “pomfret” in this file.");
        List<CsvImportRules.Row> updating = CsvImportRules.analyse(csv, ctx(Set.of("pomfret"), true)).rows();
        assertThat(updating.getFirst().product()).isNotNull();
        assertThat(updating.getFirst().update()).isTrue();
    }

    @Test
    void wholeFileProblemsAreFatal() {
        assertThat(CsvImportRules.analyse("", ctx(Set.of(), false)).fatal()).isEqualTo("The file is empty.");
        assertThat(CsvImportRules.analyse("id,name,category\nx,y,z", ctx(Set.of(), false)).fatal())
                .isEqualTo("Missing required columns: price, stock. Download the template to see the format.");
        StringBuilder big = new StringBuilder("name,category,price,stock\n");
        for (int i = 0; i < 501; i++) big.append("Item ").append(i).append(",fish,1,1\n");
        assertThat(CsvImportRules.analyse(big.toString(), ctx(Set.of(), false)).fatal()).isEqualTo("Up to 500 products per upload.");
    }

    @Test
    void parsesQuotedCellsCrlfAndBom() {
        List<List<String>> rows = CsvImportRules.parse("\uFEFFid,name\r\na,\"Salmon, \"\"fresh\"\"\"\n\nb,\"two\nlines\"");
        assertThat(rows).hasSize(3);
        assertThat(rows.get(1)).containsExactly("a", "Salmon, \"fresh\"");
        assertThat(rows.get(2)).containsExactly("b", "two\nlines");
    }
}
