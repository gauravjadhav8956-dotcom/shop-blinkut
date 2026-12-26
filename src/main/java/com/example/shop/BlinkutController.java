package com.example.shop;

import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.PostConstruct;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.*;

@RestController
public class BlinkutController {

    private final JdbcTemplate db;
    private final AtomicLong windowStart = new AtomicLong(System.currentTimeMillis());
    private final AtomicInteger windowCount = new AtomicInteger();

    public BlinkutController(JdbcTemplate db) { this.db = db; }

    @PostConstruct
    public void init() {
        db.execute("CREATE TABLE IF NOT EXISTS stock(store_id VARCHAR(100),product_id VARCHAR(100),available INT,PRIMARY KEY(store_id,product_id))");
        db.execute("CREATE TABLE IF NOT EXISTS app_users(id VARCHAR(100) PRIMARY KEY,token VARCHAR(200))");
        db.execute("CREATE TABLE IF NOT EXISTS reservations(id VARCHAR(100) PRIMARY KEY,store_id VARCHAR(100),product_id VARCHAR(100),qty INT,status VARCHAR(30),expires_at BIGINT)");
        db.execute("CREATE TABLE IF NOT EXISTS orders(id VARCHAR(100) PRIMARY KEY,reservation_id VARCHAR(100),status VARCHAR(30),idem_key VARCHAR(200) UNIQUE)");
        db.execute("CREATE TABLE IF NOT EXISTS outbox(id BIGINT AUTO_INCREMENT PRIMARY KEY,event_type VARCHAR(100),payload VARCHAR(2000),created_at BIGINT)");
    }

    private void event(String type, String payload) {
        db.update("INSERT INTO outbox(event_type,payload,created_at) VALUES(?,?,?)",
                type, payload, System.currentTimeMillis());
    }

    private void releaseExpired() {
        var rows = db.queryForList(
            "SELECT * FROM reservations WHERE status='RESERVED' AND expires_at<?",
            System.currentTimeMillis());
        for (var r : rows) {
            int n = db.update("UPDATE reservations SET status='EXPIRED' WHERE id=? AND status='RESERVED'", r.get("ID"));
            if (n == 1) {
                db.update("UPDATE stock SET available=available+? WHERE store_id=? AND product_id=?",
                        r.get("QTY"), r.get("STORE_ID"), r.get("PRODUCT_ID"));
                event("ReservationExpired", "{\"reservation_id\":\"" + r.get("ID") + "\"}");
            }
        }
    }

    @PostMapping("/api/eval/setup")
    public ResponseEntity<?> setup(@RequestBody Map<String, Object> b) {
        String store = String.valueOf(b.get("store_id"));
        String product = String.valueOf(b.get("product_id"));
        int stock = ((Number) b.get("stock")).intValue();
        int users = b.get("users") == null ? 1 : ((Number) b.get("users")).intValue();
        db.execute("DELETE FROM orders");
db.execute("DELETE FROM reservations");
db.execute("DELETE FROM app_users");
db.execute("DELETE FROM outbox");
        db.update("MERGE INTO stock(store_id,product_id,available) KEY(store_id,product_id) VALUES(?,?,?)",
                store, product, stock);
        List<Map<String, String>> out = new ArrayList<>();
        for (int i = 0; i < users; i++) {
            String id = "user-" + UUID.randomUUID();
            String token = UUID.randomUUID().toString();
            db.update("INSERT INTO app_users(id,token) VALUES(?,?)", id, token);
            out.add(Map.of("id", id, "token", token));
        }
        event("StockSeeded", "{\"store_id\":\"" + store + "\",\"product_id\":\"" + product + "\"}");
        return ResponseEntity.ok(Map.of("users", out));
    }

    @GetMapping("/api/stores/{storeId}/products")
    public List<Map<String, Object>> products(@PathVariable String storeId) {
        releaseExpired();
        return db.queryForList(
            "SELECT product_id,available AS stock FROM stock WHERE store_id=?", storeId);
    }

    @PostMapping("/api/cart/reserve")
    public ResponseEntity<?> reserve(@RequestBody Map<String, Object> b) {
        long now = System.currentTimeMillis();
        if (now - windowStart.get() > 1000) { windowStart.set(now); windowCount.set(0); }
        if (windowCount.incrementAndGet() > 2000) {
            return ResponseEntity.status(429).header("Retry-After", "1")
                    .body(Map.of("error", "too_many_requests"));
        }
        releaseExpired();
        String store = String.valueOf(b.get("store_id"));
        String product = String.valueOf(b.get("product_id"));
        int qty = b.get("qty") == null ? 1 : ((Number) b.get("qty")).intValue();
        if (qty <= 0) return ResponseEntity.status(400).body(Map.of("error", "invalid_qty"));
        int n = db.update(
            "UPDATE stock SET available=available-? WHERE store_id=? AND product_id=? AND available>=?",
            qty, store, product, qty);
        if (n == 0) {
            return ResponseEntity.status(409).body(Map.of("error", "sold_out"));
        }
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO reservations VALUES(?,?,?,?,?,?)",
                id, store, product, qty, "RESERVED", now + 5 * 60 * 1000);
        event("StockReserved", "{\"reservation_id\":\"" + id + "\",\"store_id\":\"" + store
                + "\",\"product_id\":\"" + product + "\",\"qty\":" + qty + "}");
        return ResponseEntity.ok(Map.of("reservation_id", id));
    }

    @PostMapping("/api/checkout")
    public ResponseEntity<?> checkout(@RequestBody Map<String, Object> b,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
                releaseExpired();
        String reservation = String.valueOf(b.get("reservation_id"));
        if (key != null) {
            var old = db.queryForList("SELECT * FROM orders WHERE idem_key=?", key);
            if (!old.isEmpty()) {
                return ResponseEntity.ok(Map.of("id", old.get(0).get("ID"),
                        "status", old.get(0).get("STATUS")));
            }
        }
        var r = db.queryForList("SELECT * FROM reservations WHERE id=?", reservation);
        if (r.isEmpty()) return ResponseEntity.status(404).body(Map.of("error", "reservation_not_found"));
        var existing = db.queryForList("SELECT * FROM orders WHERE reservation_id=?", reservation);
if (!existing.isEmpty()) {
    return ResponseEntity.ok(Map.of("id", existing.get(0).get("ID"), "status", existing.get(0).get("STATUS")));
}
if (!"RESERVED".equals(String.valueOf(r.get(0).get("STATUS")))) {
    return ResponseEntity.status(409).body(Map.of("error", "reservation_not_active"));
}
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO orders VALUES(?,?,?,?)", id, reservation, "PENDING_PAYMENT", key);
        event("CheckoutStarted", "{\"order_id\":\"" + id + "\",\"reservation_id\":\"" + reservation + "\"}");
        return ResponseEntity.ok(Map.of("id", id, "status", "PENDING_PAYMENT"));
    }

    @GetMapping("/api/orders/{id}")
    public ResponseEntity<?> order(@PathVariable String id) {
        var rows = db.queryForList("SELECT * FROM orders WHERE id=?", id);
        if (rows.isEmpty()) return ResponseEntity.status(404).body(Map.of("error", "not_found"));
        return ResponseEntity.ok(Map.of("id", rows.get(0).get("ID"),
                "status", rows.get(0).get("STATUS")));
    }

    @PostMapping("/api/payments/webhook")
    public ResponseEntity<?> webhook(@RequestBody String raw,
            @RequestHeader(value = "X-Signature", required = false) String sig) throws Exception {
                if (sig == null) return ResponseEntity.status(401).body(Map.of("error", "missing_signature"));
        if (sig != null) {
            String t = null, v1 = null;
            for (String part : sig.split(",")) {
                if (part.startsWith("t=")) t = part.substring(2);
                if (part.startsWith("v1=")) v1 = part.substring(3);
            }
            Mac mac = Mac.getInstance("HmacSHA256");
            
            mac.init(new SecretKeySpec(System.getenv().getOrDefault("WEBHOOK_SECRET","whsec_aiopen_r2_test").getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hash = mac.doFinal((t + "." + raw).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte x : hash) hex.append(String.format("%02x", x));
            if (!hex.toString().equals(v1)) {
                return ResponseEntity.status(401).body(Map.of("error", "bad_signature"));
            }
        }
        String orderId = raw.replaceAll(".*\"(?:order_id|orderId|id)\"\\s*:\\s*\"([^\"]+)\".*", "$1");
        boolean failed = raw.toLowerCase().contains("fail");
        var rows = db.queryForList("SELECT * FROM orders WHERE id=?", orderId);
        if (rows.isEmpty()) return ResponseEntity.ok(Map.of("received", true));
        if (String.valueOf(rows.get(0).get("STATUS")).equals("CONFIRMED")) {
            return ResponseEntity.ok(Map.of("received", true));
        }
        String reservation = String.valueOf(rows.get(0).get("RESERVATION_ID"));
        if (failed) {
            db.update("UPDATE orders SET status='FAILED' WHERE id=?", orderId);
            var r = db.queryForList("SELECT * FROM reservations WHERE id=? AND status='RESERVED'", reservation);
            if (!r.isEmpty()) {
                db.update("UPDATE reservations SET status='RELEASED' WHERE id=?", reservation);
                db.update("UPDATE stock SET available=available+? WHERE store_id=? AND product_id=?",
                        r.get(0).get("QTY"), r.get(0).get("STORE_ID"), r.get(0).get("PRODUCT_ID"));
            }
            event("PaymentFailed", "{\"order_id\":\"" + orderId + "\"}");
        } else {
            db.update("UPDATE orders SET status='CONFIRMED' WHERE id=?", orderId);
            db.update("UPDATE reservations SET status='CONFIRMED' WHERE id=?", reservation);
            event("OrderConfirmed", "{\"order_id\":\"" + orderId + "\"}");
        }
        return ResponseEntity.ok(Map.of("received", true));
    }
}
