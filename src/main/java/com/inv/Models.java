package com.inv;

import jakarta.persistence.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
class Item {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(unique = true, nullable = false) public String sku;
    @Column(nullable = false) public String name;
    public String brand;
    public String category;
    public String unit;
    public double cost;         // what we pay
    public double price;        // what we charge
    public double stock;
    public double reorderLevel;   // low-stock when stock <= reorderLevel

    static Item of(String sku, String name, String cat, String unit, double cost, double price, double stock, double reorder) {
        Item i = new Item();
        i.sku = sku; i.name = name; i.category = cat; i.unit = unit;
        i.cost = cost; i.price = price; i.stock = stock; i.reorderLevel = reorder;
        return i;
    }
}

@Entity
class Supplier {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(nullable = false) public String name;
    public String contact;
    public String email;
    public String phone;

    static Supplier of(String name, String contact, String email, String phone) {
        Supplier s = new Supplier();
        s.name = name; s.contact = contact; s.email = email; s.phone = phone;
        return s;
    }
}

/** One stock-receiving event: this supplier supplied this item. */
@Entity
class Purchase {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Long itemId;
    public Long supplierId;
    public double qty;
    public double unitCost;
    public LocalDate date;
}

@Entity
class DocLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Long itemId;
    public String description;
    public double qty;
    public double price;
}

/** A quote or an invoice. */
@Entity
class Doc {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public String type;        // QUOTE | INVOICE
    public String number;
    public String customer;
    public String customerEmail;
    public LocalDate date;
    public String status;      // QUOTE: OPEN/CONVERTED   INVOICE: UNPAID/PAID
    @Column(length = 2000) public String notes;
    public Long sourceQuoteId;
    public double total;
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "doc_id")
    public List<DocLine> lines = new ArrayList<>();
}

interface ItemRepo extends JpaRepository<Item, Long> {
    @Query("select i from Item i where lower(i.name) like lower(concat('%',:q,'%')) or lower(i.sku) like lower(concat('%',:q,'%')) or lower(i.brand) like lower(concat('%',:q,'%')) or lower(i.category) like lower(concat('%',:q,'%')) order by i.name")
    List<Item> search(@Param("q") String q);

    @Query("select i from Item i where i.stock <= i.reorderLevel order by i.stock")
    List<Item> low();

    boolean existsBySku(String sku);
}

interface SupplierRepo extends JpaRepository<Supplier, Long> {}

interface PurchaseRepo extends JpaRepository<Purchase, Long> {
    List<Purchase> findByItemIdOrderByDateDesc(Long itemId);
    List<Purchase> findBySupplierIdOrderByDateDesc(Long supplierId);
}

interface DocRepo extends JpaRepository<Doc, Long> {
    List<Doc> findByTypeOrderByIdDesc(String type);
}
