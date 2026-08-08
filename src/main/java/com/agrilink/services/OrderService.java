package com.agrilink.services;

import com.agrilink.models.*;
import java.util.ArrayList;
import java.util.List;

public class OrderService {
    private List<Order> allOrders;

    public OrderService(List<Order> loadedOrders) {
        this.allOrders = loadedOrders;
    }

    public Order placeOrder(Customer customer, Product product, int quantity) {
        if (product.getQuantity() < quantity) {
            return null;
        }
        double unitPrice = product.getCustomerPrice() > 0 ? product.getCustomerPrice() : product.getPrice();
        double totalCost = unitPrice * quantity;
        if (!customer.withdrawMoney(totalCost)) {
            return null;
        }

        int maxId = allOrders.stream()
                .map(o -> {
                    try { return Integer.parseInt(o.getOrderId().substring(3)); }
                    catch (Exception e) { return 99; }
                })
                .max(Integer::compareTo).orElse(99);
        String newOrderId = "ORD" + (maxId + 1);
        Order order = new Order(newOrderId, customer, product, quantity);
        order.updateStatus("CONFIRMED");
        allOrders.add(order);
        product.setQuantity(product.getQuantity() - quantity);
        System.out.println("Payment Successful! Order " + newOrderId + " is CONFIRMED.");
        return order;
    }

    public List<Order> getOrdersByCustomer(String customerId) {
        List<Order> customerOrders = new ArrayList<>();
        for (Order o : allOrders) {
            if (o.getCustomer().getUserId().equals(customerId)) customerOrders.add(o);
        }
        return customerOrders;
    }

    public List<Order> getOrdersByStatus(String status) {
        List<Order> matching = new ArrayList<>();
        for (Order o : allOrders) {
            if (o.getStatus().equalsIgnoreCase(status)) matching.add(o);
        }
        return matching;
    }
    
    public List<Order> getAllSystemOrders() { return allOrders; } // Needed for saving
}