package com.inv;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
class Api {
    private final ItemRepo items;
    private final SupplierRepo suppliers;
    private final PurchaseRepo purchases;
    private final DocRepo docs;

    Api(ItemRepo i, SupplierRepo s, PurchaseRepo p, DocRepo d) { items = i; suppliers = s; purchases = p; docs = d; }

    // ---------- Items ----------
    @GetMapping("/items")
    List<Item> listItems(@RequestParam(defaultValue = "") String q) {
        return q.isBlank() ? items.findAll().stream().sorted(Comparator.comparing(i -> i.name.toLowerCase())).toList() : items.search(q.trim());
    }

    @GetMapping("/items/low")
    List<Item> low() { return items.low(); }

    @PostMapping("/items")
    Item createItem(@RequestBody Item in) {
        require(in.name != null && !in.name.isBlank(), "Name is required");
        in.id = null;
        if (in.sku == null || in.sku.isBlank()) {          // no code given: generate ITM-0001, ITM-0002 ...
            in.sku = "TMP-" + UUID.randomUUID();
            Item saved = items.save(in);
            saved.sku = String.format("ITM-%04d", saved.id);
            return items.save(saved);
        }
        in.sku = in.sku.trim();
        require(!items.existsBySku(in.sku), "Item code already exists. Leave it blank to auto-generate one.");
        return items.save(in);
    }

    @PutMapping("/items/{id}")
    Item updateItem(@PathVariable Long id, @RequestBody Item in) {
        Item it = items.findById(id).orElseThrow(() -> new IllegalArgumentException("Item not found"));
        it.name = in.name; it.category = in.category; it.unit = in.unit;
        it.brand = in.brand; it.priceUnit = in.priceUnit; it.weightPerPiece = in.weightPerPiece; it.cost = in.cost; it.price = in.price; it.reorderLevel = in.reorderLevel;
        it.stock = in.stock;  // allows manual stock correction
        return items.save(it);
    }

    @DeleteMapping("/items/{id}")
    void deleteItem(@PathVariable Long id) { items.deleteById(id); }

    /** Suppliers who have supplied this item before, most recent first. */
    @GetMapping("/items/{id}/suppliers")
    List<Map<String, Object>> itemSuppliers(@PathVariable Long id) {
        Map<Long, Supplier> sup = suppliers.findAll().stream().collect(Collectors.toMap(s -> s.id, s -> s));
        Map<Long, List<Purchase>> by = purchases.findByItemIdOrderByDateDesc(id).stream()
                .collect(Collectors.groupingBy(p -> p.supplierId, LinkedHashMap::new, Collectors.toList()));
        List<Map<String, Object>> out = new ArrayList<>();
        by.forEach((sid, ps) -> {
            Supplier s = sup.get(sid);
            if (s == null) return;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("supplier", s);
            m.put("totalQty", ps.stream().mapToDouble(p -> p.qty).sum());
            m.put("totalWeight", ps.stream().mapToDouble(p -> p.weight == null ? 0 : p.weight).sum());
            m.put("lastDate", ps.get(0).date);
            m.put("lastUnitCost", ps.get(0).unitCost);
            m.put("deliveries", ps.size());
            out.add(m);
        });
        return out;
    }

    // ---------- Suppliers ----------
    @GetMapping("/suppliers")
    List<Supplier> listSuppliers() { return suppliers.findAll().stream().sorted(Comparator.comparing(s -> s.name.toLowerCase())).toList(); }

    @PostMapping("/suppliers")
    Supplier createSupplier(@RequestBody Supplier in) {
        require(in.name != null && !in.name.isBlank(), "Supplier name is required");
        in.id = null;
        return suppliers.save(in);
    }

    @PutMapping("/suppliers/{id}")
    Supplier updateSupplier(@PathVariable Long id, @RequestBody Supplier in) {
        Supplier s = suppliers.findById(id).orElseThrow(() -> new IllegalArgumentException("Supplier not found"));
        s.name = in.name; s.contact = in.contact; s.email = in.email; s.phone = in.phone;
        return suppliers.save(s);
    }

    /** Items this supplier has supplied previously. */
    @GetMapping("/suppliers/{id}/items")
    List<Map<String, Object>> supplierItems(@PathVariable Long id) {
        Map<Long, Item> byId = items.findAll().stream().collect(Collectors.toMap(i -> i.id, i -> i));
        Map<Long, List<Purchase>> by = purchases.findBySupplierIdOrderByDateDesc(id).stream()
                .collect(Collectors.groupingBy(p -> p.itemId, LinkedHashMap::new, Collectors.toList()));
        List<Map<String, Object>> out = new ArrayList<>();
        by.forEach((iid, ps) -> {
            Item it = byId.get(iid);
            if (it == null) return;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("item", it);
            m.put("totalQty", ps.stream().mapToDouble(p -> p.qty).sum());
            m.put("totalWeight", ps.stream().mapToDouble(p -> p.weight == null ? 0 : p.weight).sum());
            m.put("lastDate", ps.get(0).date);
            m.put("lastUnitCost", ps.get(0).unitCost);
            out.add(m);
        });
        return out;
    }

    // ---------- Receiving stock ----------
    record Receive(Long itemId, Long supplierId, double qty, Double weight, Double unitCost, LocalDate date) {}

    @PostMapping("/receive")
    @Transactional
    Item receive(@RequestBody Receive r) {
        require(r.qty() > 0, "Quantity must be positive");
        Item it = items.findById(r.itemId()).orElseThrow(() -> new IllegalArgumentException("Item not found"));
        require(r.supplierId() != null && suppliers.existsById(r.supplierId()), "Choose a supplier");
        Purchase p = new Purchase();
        p.itemId = it.id; p.supplierId = r.supplierId(); p.qty = r.qty();
        p.unitCost = r.unitCost() != null ? r.unitCost() : it.cost;
        if (it.byWeight()) {
            double w = r.weight() != null && r.weight() > 0 ? r.weight() : r.qty() * it.wpp();
            require(w > 0, "Enter the billed weight (this item has no average weight per piece set)");
            p.weight = round3(w);
        }
        p.date = r.date() != null ? r.date() : LocalDate.now();
        purchases.save(p);
        it.stock = round3(it.stock + r.qty());
        if (r.unitCost() != null) it.cost = r.unitCost();
        return items.save(it);
    }

    // ---------- Quotes & invoices ----------
    @GetMapping("/docs")
    List<Doc> listDocs(@RequestParam String type) { return docs.findByTypeOrderByIdDesc(type.toUpperCase()); }

    @GetMapping("/docs/{id}")
    Doc getDoc(@PathVariable Long id) { return docs.findById(id).orElseThrow(() -> new IllegalArgumentException("Document not found")); }

    @PostMapping("/docs")
    @Transactional
    Doc createDoc(@RequestBody Doc in) {
        String type = in.type == null ? "" : in.type.toUpperCase();
        require(type.equals("QUOTE") || type.equals("INVOICE"), "Type must be QUOTE or INVOICE");
        require(in.customer != null && !in.customer.isBlank(), "Customer is required");
        require(in.lines != null && !in.lines.isEmpty(), "Add at least one line");
        Doc d = new Doc();
        d.type = type; d.customer = in.customer; d.customerEmail = in.customerEmail; d.notes = in.notes;
        d.date = LocalDate.now();
        d.status = type.equals("QUOTE") ? "OPEN" : "UNPAID";
        for (DocLine l : in.lines) {
            require(l.qty > 0, "Line quantity must be positive");
            DocLine n = new DocLine();
            n.itemId = l.itemId; n.qty = l.qty;
            if (l.itemId != null) {
                Item it = items.findById(l.itemId).orElseThrow(() -> new IllegalArgumentException("Item not found"));
                n.description = (it.brand != null && !it.brand.isBlank() ? it.brand.trim() + " " : "") + it.name;
                n.price = l.price > 0 ? l.price : it.price;
                n.unit = it.unit;
                if (it.byWeight()) {
                    n.priceUnit = it.priceUnit;
                    double w = l.weight != null && l.weight > 0 ? l.weight : l.qty * it.wpp();
                    require(w > 0, "Enter the billed weight for " + it.name);
                    n.weight = round3(w);
                }
            } else { n.description = l.description; n.price = l.price; }
            d.lines.add(n);
        }
        return finish(d);
    }

    /** Turn an open quote into an invoice. */
    @PostMapping("/docs/{id}/convert")
    @Transactional
    Doc convert(@PathVariable Long id) {
        Doc q = getDoc(id);
        require(q.type.equals("QUOTE") && q.status.equals("OPEN"), "Only open quotes can be converted");
        Doc d = new Doc();
        d.type = "INVOICE"; d.status = "UNPAID"; d.date = LocalDate.now();
        d.customer = q.customer; d.customerEmail = q.customerEmail; d.notes = q.notes; d.sourceQuoteId = q.id;
        for (DocLine l : q.lines) {
            DocLine n = new DocLine();
            n.itemId = l.itemId; n.description = l.description; n.qty = l.qty; n.price = l.price;
            n.weight = l.weight; n.unit = l.unit; n.priceUnit = l.priceUnit;
            d.lines.add(n);
        }
        Doc inv = finish(d);
        q.status = "CONVERTED";
        docs.save(q);
        return inv;
    }

    @PostMapping("/docs/{id}/pay")
    Doc pay(@PathVariable Long id) {
        Doc d = getDoc(id);
        require(d.type.equals("INVOICE"), "Only invoices can be paid");
        d.status = "PAID";
        return docs.save(d);
    }

    /** Totals, numbering, and (for invoices) stock deduction. Stock check fails the whole transaction. */
    private Doc finish(Doc d) {
        if (d.type.equals("INVOICE")) {
            for (DocLine l : d.lines) {
                if (l.itemId == null) continue;
                Item it = items.findById(l.itemId).orElseThrow();
                require(it.stock >= l.qty, "Not enough stock for " + it.name + " (have " + fmt(it.stock) + ", need " + fmt(l.qty) + ")");
                it.stock = round3(it.stock - l.qty);
                items.save(it);
            }
        }
        d.total = Math.round(d.lines.stream().mapToDouble(l -> Math.round((l.weight != null && l.weight > 0 ? l.weight : l.qty) * l.price * 100) / 100.0).sum() * 100) / 100.0;
        d.number = "TMP";
        d = docs.saveAndFlush(d);
        d.number = (d.type.equals("QUOTE") ? "Q-" : "INV-") + String.format("%04d", d.id);
        return docs.save(d);
    }

    // ---------- Dashboard ----------
    @GetMapping("/summary")
    Map<String, Object> summary() {
        List<Item> all = items.findAll();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("itemCount", all.size());
        m.put("lowCount", items.low().size());
        m.put("stockValue", Math.round(all.stream().mapToDouble(Item::stockValue).sum() * 100) / 100.0);
        m.put("supplierCount", suppliers.count());
        m.put("openQuotes", docs.findByTypeOrderByIdDesc("QUOTE").stream().filter(d -> d.status.equals("OPEN")).count());
        m.put("unpaidInvoices", docs.findByTypeOrderByIdDesc("INVOICE").stream().filter(d -> d.status.equals("UNPAID")).count());
        return m;
    }

    private static double round3(double d) { return Math.round(d * 1000) / 1000.0; }
    private static String fmt(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d); }
    private static void require(boolean ok, String msg) { if (!ok) throw new IllegalArgumentException(msg); }
}

@RestControllerAdvice
class Errors {
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> bad(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
    }
}
