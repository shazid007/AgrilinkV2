package com.agrilink.agrilink_web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.agrilink.exceptions.AuthenticationException;
import com.agrilink.models.CatalogItem;
import com.agrilink.models.Product;
import com.agrilink.models.User;
import com.agrilink.services.AuthService;
import com.agrilink.services.OrderService;
import com.agrilink.services.ProductService;
import com.agrilink.services.TransportService;

@RestController
public class WebController {
    private final AppData appData;
    private final AuthService authService;
    private final ProductService productService;
    private final OrderService orderService;
    private final TransportService transportService;
    private final List<CatalogItem> catalogItems;

    public WebController(AppData appData) {
        this.appData = appData;
        this.authService = appData.getAuthService();
        this.productService = appData.getProductService();
        this.orderService = appData.getOrderService();
        this.transportService = appData.getTransportService();
        this.catalogItems = appData.getCatalogItems();
    }

    @GetMapping("/api/catalog")
    public List<CatalogItem> catalog() {
        return catalogItems;
    }

    @PostMapping("/api/catalog")
    public ResponseEntity<?> addCatalogItem(@RequestBody Map<String, Object> body) {
        String name = (String) body.get("name");
        String grade = (String) body.get("grade");
        Object priceObj = body.get("farmerPrice");

        if (name == null || name.isBlank() || grade == null || grade.isBlank() || priceObj == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing fields"));
        }

        double farmerPrice;
        try {
            farmerPrice = Double.parseDouble(priceObj.toString());
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid price"));
        }

        int maxId = catalogItems.stream()
                .map(c -> {
                    try { return Integer.parseInt(c.getItemId().substring(2)); } 
                    catch (Exception e) { return 0; }
                })
                .max(Integer::compareTo).orElse(0);
        String itemId = "CI" + (maxId + 1);
        CatalogItem item = new CatalogItem(itemId, name.trim(), grade.trim(), farmerPrice);
        catalogItems.add(item);
        appData.saveAll();
        return ResponseEntity.ok(Map.of("status", "added", "itemId", itemId));
    }

    @DeleteMapping("/api/catalog/{itemId}")
    public ResponseEntity<?> deleteCatalogItem(@PathVariable String itemId) {
        var it = catalogItems.stream().filter(c -> c.getItemId().equals(itemId)).findFirst();
        if (it.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error", "Item not found"));
        catalogItems.remove(it.get());
        appData.saveAll();
        return ResponseEntity.ok(Map.of("status", "deleted", "itemId", itemId));
    }

    @PutMapping("/api/catalog/{itemId}")
    public ResponseEntity<?> updateCatalogItem(@PathVariable String itemId, @RequestBody Map<String, Object> body) {
        var itOpt = catalogItems.stream().filter(c -> c.getItemId().equals(itemId)).findFirst();
        if (itOpt.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error", "Item not found"));
        CatalogItem existing = itOpt.get();

        String name = body.get("name") != null ? body.get("name").toString().trim() : existing.getName();
        String grade = body.get("grade") != null ? body.get("grade").toString().trim() : existing.getGrade();
        double farmerPrice = existing.getFarmerPrice();
        if (body.get("farmerPrice") != null) {
            try { farmerPrice = Double.parseDouble(body.get("farmerPrice").toString()); }
            catch (NumberFormatException e) { return ResponseEntity.badRequest().body(Map.of("error","Invalid price")); }
        }

        // replace item in list (preserve ordering)
        int idx = catalogItems.indexOf(existing);
        CatalogItem updated = new CatalogItem(itemId, name, grade, farmerPrice);
        updated.setCustomerPrice(existing.getCustomerPrice());
        updated.setPhotoFilename(existing.getPhotoFilename());
        catalogItems.set(idx, updated);
        appData.saveAll();
        return ResponseEntity.ok(Map.of("status","updated","itemId",itemId));
    }

    @PostMapping(value = "/api/catalog/{itemId}/publish", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> publishCatalogItem(@PathVariable String itemId,
                                                @RequestParam(value = "customerPrice", required = false) String customerPriceStr,
                                                @RequestPart(value = "image", required = false) org.springframework.web.multipart.MultipartFile image) {
        var itOpt = catalogItems.stream().filter(c -> c.getItemId().equals(itemId)).findFirst();
        if (itOpt.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error", "Item not found"));
        CatalogItem item = itOpt.get();

        if (customerPriceStr != null && !customerPriceStr.isBlank()) {
            try {
                item.setCustomerPrice(Double.parseDouble(customerPriceStr));
            } catch (NumberFormatException e) {
                return ResponseEntity.badRequest().body(Map.of("error","Invalid price"));
            }
        }

        if (image != null && !image.isEmpty()) {
            try {
                String uploadsDir = System.getProperty("user.dir") + "/src/main/resources/static/uploads";
                java.nio.file.Path uploadsPath = java.nio.file.Paths.get(uploadsDir);
                if (!java.nio.file.Files.exists(uploadsPath)) java.nio.file.Files.createDirectories(uploadsPath);
                String original = java.nio.file.Paths.get(image.getOriginalFilename()).getFileName().toString();
                String ext = original.contains(".") ? original.substring(original.lastIndexOf(".")) : "";
                String newName = java.util.UUID.randomUUID().toString() + ext;
                java.nio.file.Path dest = uploadsPath.resolve(newName);
                image.transferTo(dest.toFile());
                item.setPhotoFilename(newName);
            } catch (java.io.IOException e) {
                e.printStackTrace();
                return ResponseEntity.status(500).body(Map.of("error","Failed to save image"));
            }
        }

        appData.saveAll();
        return ResponseEntity.ok(Map.of("status", "published", "itemId", itemId));
    }

    @GetMapping("/api/products")
    public List<Product> products() {
        return productService.getAvailableProducts();
    }

    @GetMapping("/api/shop/catalog")
    public List<Map<String, Object>> shopCatalog() {
        List<Map<String, Object>> shopItems = new java.util.ArrayList<>();
        List<Product> allProducts = productService.getAllProducts();
        
        for (CatalogItem c : catalogItems) {
            // Find all products that match this catalog item and are in the warehouse
            int totalStock = allProducts.stream()
                    .filter(p -> p.getName().equals(c.getName()) && p.getGrade().equals(c.getGrade()) 
                            && ("IN_WAREHOUSE".equals(p.getStatus()) || "READY_FOR_SALE".equals(p.getStatus())) && p.getQuantity() > 0)
                    .mapToInt(Product::getQuantity).sum();
            
            Map<String, Object> item = new java.util.HashMap<>();
            item.put("productId", c.getItemId()); // Use CatalogItem ID for the shop
            item.put("name", c.getName());
            item.put("grade", c.getGrade());
            item.put("customerPrice", c.getCustomerPrice() > 0 ? c.getCustomerPrice() : c.getFarmerPrice());
            item.put("price", c.getFarmerPrice());
            item.put("quantity", totalStock);
            item.put("photoFilename", c.getPhotoFilename());
            
            shopItems.add(item);
        }
        return shopItems;
    }

    @PostMapping("/api/orders")
    public ResponseEntity<?> placeOrder(@RequestBody Map<String, Object> body) {
        try {
            String customerId = (String) body.get("customerId");
            String productId = (String) body.get("productId");
            Object quantityObj = body.get("quantity");

            if (customerId == null || productId == null || quantityObj == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "Missing order fields"));
            }

            int quantity;
            try {
                quantity = Integer.parseInt(quantityObj.toString());
            } catch (NumberFormatException e) {
                return ResponseEntity.badRequest().body(Map.of("error", "Invalid quantity"));
            }
            if (quantity <= 0) {
                return ResponseEntity.badRequest().body(Map.of("error", "Quantity must be greater than zero"));
            }

            var user = appData.getUserById(customerId);
            if (!(user instanceof com.agrilink.models.Customer customer)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Customer not found or invalid"));
            }

            var productOpt = productService.getAllProducts().stream()
                    .filter(p -> p.getProductId().equals(productId))
                    .findFirst();
            if (productOpt.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Product not found"));
            }

            Product product = productOpt.get();
            if (!product.isApproved() || !"READY_FOR_SALE".equals(product.getStatus())) {
                return ResponseEntity.badRequest().body(Map.of("error", "Product is not available for sale"));
            }
            if (product.getQuantity() < quantity) {
                return ResponseEntity.badRequest().body(Map.of("error", "Not enough stock available"));
            }

            double unitPrice = product.getCustomerPrice() > 0 ? product.getCustomerPrice() : product.getPrice();
            double totalCost = unitPrice * quantity;
            if (user.getWalletBalance() < totalCost) {
                return ResponseEntity.badRequest().body(Map.of("error", "Insufficient wallet balance"));
            }

            var order = orderService.placeOrder(customer, product, quantity);
            if (order == null) {
                return ResponseEntity.status(500).body(Map.of("error", "Unable to place order"));
            }

            appData.saveAll();
            return ResponseEntity.ok(Map.of("status", "confirmed", "orderId", order.getOrderId(), "total", order.getTotalAmount()));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500).body(Map.of(
                    "error", "Order processing failed",
                    "message", e.getMessage(),
                    "type", e.getClass().getSimpleName()
            ));
        }
    }

    @PostMapping("/api/checkout")
    public ResponseEntity<?> checkout(@RequestBody Map<String, Object> body) {
        try {
            String customerId = (String) body.get("customerId");
            List<Map<String, Object>> cartItems = (List<Map<String, Object>>) body.get("cart");

            if (customerId == null || cartItems == null || cartItems.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Missing customerId or empty cart"));
            }

            var user = appData.getUserById(customerId);
            if (!(user instanceof com.agrilink.models.Customer customer)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Customer not found or invalid"));
            }

            // Phase 1: Validate stock and calculate total cost
            double totalCost = 0;
            List<java.util.Map.Entry<Product, Integer>> pendingOrders = new java.util.ArrayList<>();
            for (Map<String, Object> item : cartItems) {
                String reqProductId = (String) item.get("productId");
                int reqQuantity = Integer.parseInt(item.get("quantity").toString());

                if (reqProductId.startsWith("CI")) {
                    var catalogOpt = catalogItems.stream().filter(c -> c.getItemId().equals(reqProductId)).findFirst();
                    if (catalogOpt.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error", "Catalog item not found: " + reqProductId));
                    
                    CatalogItem cItem = catalogOpt.get();
                    String name = cItem.getName();
                    String grade = cItem.getGrade();
                    
                    List<Product> matchingProducts = productService.getAllProducts().stream()
                            .filter(p -> p.getName().equals(name) && p.getGrade().equals(grade) 
                                    && ("IN_WAREHOUSE".equals(p.getStatus()) || "READY_FOR_SALE".equals(p.getStatus())) && p.getQuantity() > 0)
                            .collect(java.util.stream.Collectors.toList());
                            
                    int totalAvailable = matchingProducts.stream().mapToInt(Product::getQuantity).sum();
                    if (totalAvailable < reqQuantity) {
                        return ResponseEntity.badRequest().body(Map.of("error", "Not enough stock available for: " + name + " (Grade " + grade + ")"));
                    }
                    
                    int remainingToFulfill = reqQuantity;
                    for (Product p : matchingProducts) {
                        if (remainingToFulfill <= 0) break;
                        
                        int allocation = Math.min(p.getQuantity(), remainingToFulfill);
                        double unitPrice = cItem.getCustomerPrice() > 0 ? cItem.getCustomerPrice() : cItem.getFarmerPrice();
                        totalCost += unitPrice * allocation;
                        p.setCustomerPrice(unitPrice);
                        
                        pendingOrders.add(new java.util.AbstractMap.SimpleEntry<>(p, allocation));
                        remainingToFulfill -= allocation;
                    }
                } else if (reqProductId.contains("|")) {
                    String[] parts = reqProductId.split("\\|");
                    String name = parts[0];
                    String grade = parts[1];
                    
                    List<Product> matchingProducts = productService.getAllProducts().stream()
                            .filter(p -> p.getName().equals(name) && p.getGrade().equals(grade) 
                                    && ("IN_WAREHOUSE".equals(p.getStatus()) || "READY_FOR_SALE".equals(p.getStatus())) && p.getQuantity() > 0)
                            .collect(java.util.stream.Collectors.toList());
                            
                    int totalAvailable = matchingProducts.stream().mapToInt(Product::getQuantity).sum();
                    if (totalAvailable < reqQuantity) {
                        return ResponseEntity.badRequest().body(Map.of("error", "Not enough stock available for: " + name + " (Grade " + grade + ")"));
                    }
                    
                    int remainingToFulfill = reqQuantity;
                    for (Product p : matchingProducts) {
                        if (remainingToFulfill <= 0) break;
                        
                        int allocation = Math.min(p.getQuantity(), remainingToFulfill);
                        double unitPrice = p.getCustomerPrice() > 0 ? p.getCustomerPrice() : p.getPrice();
                        totalCost += unitPrice * allocation;
                        p.setCustomerPrice(unitPrice);
                        
                        pendingOrders.add(new java.util.AbstractMap.SimpleEntry<>(p, allocation));
                        remainingToFulfill -= allocation;
                    }
                } else {
                    // Fallback for non-aggregated items (legacy support)
                    var productOpt = productService.getAllProducts().stream()
                            .filter(p -> p.getProductId().equals(reqProductId))
                            .findFirst();
                    if (productOpt.isEmpty()) {
                        return ResponseEntity.badRequest().body(Map.of("error", "Product not found: " + reqProductId));
                    }

                    Product product = productOpt.get();
                    if (!product.isApproved() || !"READY_FOR_SALE".equals(product.getStatus())) {
                        return ResponseEntity.badRequest().body(Map.of("error", "Product is not available for sale: " + product.getName()));
                    }
                    if (product.getQuantity() < reqQuantity) {
                        return ResponseEntity.badRequest().body(Map.of("error", "Not enough stock available for: " + product.getName()));
                    }

                    double unitPrice = product.getCustomerPrice() > 0 ? product.getCustomerPrice() : product.getPrice();
                    totalCost += unitPrice * reqQuantity;
                    product.setCustomerPrice(unitPrice);
                    
                    pendingOrders.add(new java.util.AbstractMap.SimpleEntry<>(product, reqQuantity));
                }
            }

            // Phase 2: Check balance
            if (customer.getWalletBalance() < totalCost) {
                return ResponseEntity.badRequest().body(Map.of("error", "Insufficient wallet balance for total cart cost of $" + String.format("%.2f", totalCost)));
            }

            // Phase 3: Process orders transactionally
            List<String> orderIds = new java.util.ArrayList<>();
            for (java.util.Map.Entry<Product, Integer> od : pendingOrders) {
                var order = orderService.placeOrder(customer, od.getKey(), od.getValue());
                if (order == null) {
                    return ResponseEntity.status(500).body(Map.of("error", "Unable to place order for " + od.getKey().getName()));
                }
                orderIds.add(order.getOrderId());
            }

            // Transfer money to Admin
            User admin = appData.getUserById("A1");
            if (admin != null) {
                admin.addMoney(totalCost);
            }

            appData.saveAll();
            return ResponseEntity.ok(Map.of(
                "status", "success", 
                "message", "Checkout complete", 
                "orderIds", orderIds, 
                "totalPaid", totalCost
            ));

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500).body(Map.of("error", "Checkout processing failed", "message", e.getMessage()));
        }
    }

    @PostMapping("/api/products")
    public ResponseEntity<?> submitProduct(@RequestBody Map<String, Object> body) {
        String farmerId = (String) body.get("farmerId");
        String itemId = (String) body.get("itemId");
        Object qtyObj = body.get("quantity");

        if (farmerId == null || farmerId.isBlank() || itemId == null || itemId.isBlank() || qtyObj == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing fields"));
        }

        int qty;
        try { qty = Integer.parseInt(qtyObj.toString()); } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid quantity"));
        }
        if (qty <= 0) return ResponseEntity.badRequest().body(Map.of("error","Quantity must be > 0"));

        var catalogOpt = catalogItems.stream().filter(c -> c.getItemId().equals(itemId)).findFirst();
        if (catalogOpt.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error","Catalog item not found"));
        CatalogItem ci = catalogOpt.get();

        int maxId = productService.getAllProducts().stream()
                .map(prod -> {
                    try { return Integer.parseInt(prod.getProductId().substring(1)); } 
                    catch (Exception e) { return 0; }
                })
                .max(Integer::compareTo).orElse(0);
        String productId = "P" + (maxId + 1);
        Product p = new Product(productId, farmerId, ci.getName(), ci.getFarmerPrice(), ci.getGrade(), qty);
        productService.addProduct(p);
        appData.saveAll();
        return ResponseEntity.ok(Map.of("status","submitted","productId",productId));
    }

    @GetMapping("/api/products/by-farmer")
    public List<Product> productsByFarmer(@RequestParam String farmerId) {
        List<Product> result = new java.util.ArrayList<>();
        for (Product p : productService.getAllProducts()) {
            if (p.getFarmerId() != null && p.getFarmerId().equals(farmerId)) result.add(p);
        }
        return result;
    }

    @PostMapping("/api/register")
    public ResponseEntity<?> register(@RequestBody Map<String, String> body) {
        String id = body.get("id");
        String name = body.get("name");
        String email = body.get("email");
        String password = body.get("password");
        String role = body.get("role");
        if (name == null || email == null || password == null || role == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing fields"));
        }
        if (id == null || id.isBlank()) {
            int maxId = authService.getAllUsers().stream()
                    .filter(u -> u.getRole().equalsIgnoreCase(role))
                    .map(u -> {
                        try { return Integer.parseInt(u.getUserId().substring(1)); }
                        catch (Exception e) { return 0; }
                    })
                    .max(Integer::compareTo).orElse(0);
            String rolePrefix = role.length() > 0 ? role.substring(0, 1).toUpperCase() : "U";
            id = rolePrefix + (maxId + 1);
        }
        User user;
        switch (role.toUpperCase()) {
            case "FARMER":
                user = new com.agrilink.models.Farmer(id, name, email, password);
                break;
            case "CUSTOMER":
                user = new com.agrilink.models.Customer(id, name, email, password);
                break;
            default:
                return ResponseEntity.badRequest().body(Map.of("error", "Invalid role"));
        }
        authService.registerUser(user);
        appData.saveAll();
        return ResponseEntity.ok(Map.of("status", "registered", "id", id));
    }

    @GetMapping("/api/pending-products")
    public List<Product> pendingProducts() {
        return productService.getPendingApprovalProducts();
    }

    @PostMapping("/api/products/{productId}/approve")
    public ResponseEntity<?> approveProduct(@PathVariable String productId) {
        System.out.println("[DEBUG] approveProduct called for productId=" + productId);
        var pOpt = productService.getAllProducts().stream().filter(p -> p.getProductId().equals(productId)).findFirst();
        if (pOpt.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error","Product not found"));
        
        Product p = pOpt.get();
        double cost = p.getPrice() * p.getQuantity();
        
        User admin = appData.getUserById("A1");
        if (admin != null) {
            if (admin.getWalletBalance() < cost) {
                return ResponseEntity.badRequest().body(Map.of("error", "Insufficient admin funds to approve. Required: $" + String.format("%.2f", cost)));
            }
            if (!admin.withdrawMoney(cost)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Failed to withdraw admin funds."));
            }
        }
        
        String farmerId = p.getFarmerId();
        if (farmerId != null) {
            User farmer = appData.getUserById(farmerId);
            if (farmer != null) {
                farmer.addMoney(cost);
            }
        }

        productService.approveProduct(productId);
        appData.saveAll();
        return ResponseEntity.ok(Map.of("status","approved","productId",productId));
    }

    @DeleteMapping("/api/products/{productId}")
    public ResponseEntity<?> deleteProduct(@PathVariable String productId) {
        var list = productService.getAllProducts();
        var it = list.stream().filter(p -> p.getProductId().equals(productId)).findFirst();
        if (it.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error","Product not found"));
        list.remove(it.get());
        appData.saveAll();
        return ResponseEntity.ok(Map.of("status","deleted","productId",productId));
    }

    @PutMapping("/api/products/{productId}")
    public ResponseEntity<?> updateProduct(@PathVariable String productId, @RequestBody Map<String, Object> body) {
        var it = productService.getAllProducts().stream().filter(p -> p.getProductId().equals(productId)).findFirst();
        if (it.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error","Product not found"));
        Product p = it.get();
        if (body.get("customerPrice") != null) {
            try {
                double price = Double.parseDouble(body.get("customerPrice").toString());
                if (price <= 0) return ResponseEntity.badRequest().body(Map.of("error","Customer price must be greater than zero"));
                p.setCustomerPrice(price);
            } catch (NumberFormatException e) {
                return ResponseEntity.badRequest().body(Map.of("error","Invalid customerPrice"));
            }
        }
        if (body.get("status") != null) {
            String status = body.get("status").toString();
            if (status.equals("IN_WAREHOUSE") || status.equals("READY_FOR_SALE") || status.equals("PENDING_PICKUP") || status.equals("PENDING_APPROVAL")) {
                p.setStatus(status);
            } else {
                return ResponseEntity.badRequest().body(Map.of("error","Invalid status"));
            }
        }
        if (body.get("photoFilename") != null) {
            p.setPhotoFilename(body.get("photoFilename").toString());
        }
        appData.saveAll();
        return ResponseEntity.ok(Map.of("status","updated","productId",productId));
    }

    @GetMapping("/api/pending-pickups")
    public List<Product> pendingPickups() {
        List<Product> list = new java.util.ArrayList<>();
        for (Product p : productService.getAllProducts()) {
            if ("PENDING_PICKUP".equals(p.getStatus())) list.add(p);
        }
        return list;
    }

    @GetMapping("/api/in-warehouse")
    public List<Product> inWarehouse() {
        List<Product> list = new java.util.ArrayList<>();
        for (Product p : productService.getAllProducts()) {
            if ("IN_WAREHOUSE".equals(p.getStatus())) list.add(p);
        }
        return list;
    }

    // Debug: return all products with full info
    @GetMapping("/api/debug/products")
    public List<Product> debugAllProducts() {
        return productService.getAllProducts();
    }

    @PostMapping("/api/pickups/{productId}/collected")
    public ResponseEntity<?> pickupCollected(@PathVariable String productId) {
        System.out.println("[DEBUG] pickupCollected called for productId=" + productId);
        var it = productService.getAllProducts().stream().filter(p -> p.getProductId().equals(productId)).findFirst();
        if (it.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error","Product not found"));
        Product p = it.get();
        if (!"PENDING_PICKUP".equals(p.getStatus())) return ResponseEntity.badRequest().body(Map.of("error","Product not pending pickup"));

        // mark as in warehouse
        p.setStatus("IN_WAREHOUSE");

        System.out.println("[DEBUG] product " + productId + " marked IN_WAREHOUSE");

        // The farmer is now paid during the Admin Approval stage.
        // We no longer pay them during pickup.

        appData.saveAll();
        return ResponseEntity.ok(Map.of("status","collected","productId",productId));
    }

    @PostMapping(value = "/api/products/{productId}/ready-for-sale", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> markReadyForSale(@PathVariable String productId,
                                              @RequestParam(value = "customerPrice", required = false) String customerPriceStr,
                                              @RequestPart(value = "image", required = false) MultipartFile image) {
        var it = productService.getAllProducts().stream().filter(p -> p.getProductId().equals(productId)).findFirst();
        if (it.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error","Product not found"));
        Product p = it.get();
        double customerPrice;
        if (customerPriceStr == null || customerPriceStr.isBlank()) {
            var match = productService.getAllProducts().stream()
                    .filter(q -> q.getName().equals(p.getName()) && q.getGrade().equals(p.getGrade())
                            && "READY_FOR_SALE".equals(q.getStatus()) && q.getCustomerPrice() > 0)
                    .findFirst();
            if (match.isPresent()) {
                customerPrice = match.get().getCustomerPrice();
            } else {
                return ResponseEntity.badRequest().body(Map.of("error","Customer price required for this product"));
            }
        } else {
            try { customerPrice = Double.parseDouble(customerPriceStr); } catch (NumberFormatException e) {
                return ResponseEntity.badRequest().body(Map.of("error","Invalid price"));
            }
        }
        p.setCustomerPrice(customerPrice);
        p.setStatus("READY_FOR_SALE");

        // handle image upload
        if (image != null && !image.isEmpty()) {
            try {
                String uploadsDir = System.getProperty("user.dir") + "/src/main/resources/static/uploads";
                Path uploadsPath = Paths.get(uploadsDir);
                if (!Files.exists(uploadsPath)) Files.createDirectories(uploadsPath);
                String original = Paths.get(image.getOriginalFilename()).getFileName().toString();
                String filename = productId + "_" + System.currentTimeMillis() + "_" + original;
                Path target = uploadsPath.resolve(filename);
                Files.copy(image.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
                p.setPhotoFilename(filename);
            } catch (IOException e) {
                return ResponseEntity.status(500).body(Map.of("error","Failed to save image"));
            }
        }

        appData.saveAll();
        return ResponseEntity.ok(Map.of("status","ready","productId",productId));
    }

    @GetMapping("/api/stats")
    public Map<String, Object> stats() {
        return Map.of(
            "totalUsers", authService.getAllUsers().size(),
            "pendingApprovals", productService.getPendingApprovalProducts().size(),
            "totalTransactions", orderService.getAllSystemOrders().size()
        );
    }

    @PostMapping("/api/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> body) {
        String email = body.get("email");
        String password = body.get("password");
        try {
            var user = authService.login(email, password);
            return ResponseEntity.ok(Map.of(
                    "userId", user.getUserId(),
                    "name", user.getName(),
                    "email", user.getEmail(),
                    "role", user.getRole()
            ));
        } catch (AuthenticationException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/api/users")
    public List<User> users() {
        return authService.getAllUsers();
    }

    @DeleteMapping("/api/users/{userId}")
    public ResponseEntity<?> deleteUser(@PathVariable String userId) {
        User user = appData.getUserById(userId);
        if (user == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "User not found"));
        }
        if ("ADMIN".equalsIgnoreCase(user.getRole()) || "TRANSPORT".equalsIgnoreCase(user.getRole())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Cannot delete admin or transport users"));
        }
        boolean removed = authService.removeUser(userId);
        if (!removed) {
            return ResponseEntity.badRequest().body(Map.of("error", "Failed to delete user"));
        }
        appData.saveAll();
        return ResponseEntity.ok(Map.of("status", "deleted", "userId", userId));
    }

    @GetMapping("/api/orders")
    public List<com.agrilink.models.Order> orders(@RequestParam(required = false) String customerId,
                                                  @RequestParam(required = false) String status) {
        if (customerId != null && status != null) {
            List<com.agrilink.models.Order> filtered = new java.util.ArrayList<>();
            for (var order : orderService.getOrdersByCustomer(customerId)) {
                if (order.getStatus().equalsIgnoreCase(status)) filtered.add(order);
            }
            return filtered;
        }
        if (customerId != null) {
            return orderService.getOrdersByCustomer(customerId);
        }
        if (status != null) {
            return orderService.getOrdersByStatus(status);
        }
        return orderService.getAllSystemOrders();
    }

    @GetMapping("/api/orders/pending-delivery")
    public List<com.agrilink.models.Order> pendingDeliveryOrders() {
        return orderService.getOrdersByStatus("CONFIRMED");
    }

    @PostMapping("/api/orders/{orderId}/deliver")
    public ResponseEntity<?> deliverOrder(@PathVariable String orderId) {
        var orderOpt = orderService.getAllSystemOrders().stream()
                .filter(o -> o.getOrderId().equals(orderId))
                .findFirst();
        if (orderOpt.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Order not found"));
        }
        var order = orderOpt.get();
        if (!"CONFIRMED" .equals(order.getStatus())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Order is not pending delivery"));
        }
        
        // Mark as delivered
        order.updateStatus("DELIVERED");
        
        // The farmer is already credited when the Transport Driver picks up the item.
        // Therefore, we no longer credit the farmer here upon delivery to avoid double payouts.

        appData.saveAll();
        return ResponseEntity.ok(Map.of("status", "delivered", "orderId", orderId));
    }

    @GetMapping("/api/user")
    public ResponseEntity<?> getUser(@RequestParam String userId) {
        User user = appData.getUserById(userId);
        if (user == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "User not found"));
        }
        return ResponseEntity.ok(Map.of(
                "userId", user.getUserId(),
                "name", user.getName(),
                "email", user.getEmail(),
                "role", user.getRole(),
                "walletBalance", user.getWalletBalance()
        ));
    }

    @PostMapping("/api/user/wallet")
    public ResponseEntity<?> updateWallet(@RequestBody Map<String, Object> body) {
        String userId = (String) body.get("userId");
        Object amountObj = body.get("amount");
        String action = (String) body.get("action");

        if (userId == null || amountObj == null || action == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing wallet parameters"));
        }

        User user = appData.getUserById(userId);
        if (user == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "User not found"));
        }

        double amount;
        try {
            amount = Double.parseDouble(amountObj.toString());
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid amount"));
        }

        if (amount <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Amount must be greater than zero"));
        }

        if (action.equalsIgnoreCase("WITHDRAW")) {
            if (!user.withdrawMoney(amount)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Insufficient wallet balance"));
            }
        } else {
            user.addMoney(amount);
        }

        appData.saveAll();
        return ResponseEntity.ok(Map.of("status", "updated", "walletBalance", user.getWalletBalance()));
    }

    @GetMapping("/api/ping")
    public Map<String, String> ping() {
        return Map.of("status", "ok");
    }
}
