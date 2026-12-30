package com.inv;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.time.LocalDate;

@SpringBootApplication
public class App {
    public static void main(String[] args) { SpringApplication.run(App.class, args); }

    /** Loads a little sample data on first run so the UI isn't empty. */
    @Bean
    @org.springframework.core.annotation.Order(1)
    CommandLineRunner migrate(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        // Quantities used to be whole numbers; allow decimals (e.g. 2.5 kg). Safe to run repeatedly.
        return a -> {
            for (String sql : new String[]{
                "ALTER TABLE item ALTER COLUMN stock TYPE double precision",
                "ALTER TABLE item ALTER COLUMN reorder_level TYPE double precision",
                "ALTER TABLE purchase ALTER COLUMN qty TYPE double precision",
                "ALTER TABLE doc_line ALTER COLUMN qty TYPE double precision"}) {
                try { jdbc.execute(sql); } catch (Exception e) { System.err.println("migration skipped: " + sql + " -> " + e.getMessage()); }
            }
        };
    }

    @Bean
    @org.springframework.core.annotation.Order(2)
    CommandLineRunner seed(ItemRepo items, SupplierRepo suppliers, PurchaseRepo purchases) {
        return a -> {
            if (items.count() > 0) return;
            Supplier s1 = suppliers.save(Supplier.of("Acme Wholesale", "Raj Patel", "sales@acme.example", "+91 98000 11111"));
            Supplier s2 = suppliers.save(Supplier.of("Globex Traders", "Mina Shah", "orders@globex.example", "+91 98000 22222"));
            Item a1 = items.save(Item.of("HAM-001", "Claw Hammer", "Tools", "pcs", 6.5, 12.0, 0, 10));
            Item a2 = items.save(Item.of("SCR-010", "Screwdriver Set", "Tools", "set", 8.0, 15.0, 0, 8));
            Item a3 = items.save(Item.of("GLV-020", "Work Gloves", "Safety", "pair", 2.0, 4.5, 0, 25));
            for (Object[] r : new Object[][]{{a1, s1, 40, 6.5}, {a2, s1, 12, 8.0}, {a3, s2, 20, 2.0}, {a1, s2, 5, 6.8}}) {
                Item it = (Item) r[0]; Supplier su = (Supplier) r[1];
                double q = ((Number) r[2]).doubleValue();
                Purchase p = new Purchase();
                p.itemId = it.id; p.supplierId = su.id; p.qty = q; p.unitCost = (Double) r[3]; p.date = LocalDate.now().minusDays(20);
                purchases.save(p);
                it.stock += q; items.save(it);
            }
        };
    }
}
