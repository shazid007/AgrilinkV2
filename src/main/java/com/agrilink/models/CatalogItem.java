package com.agrilink.models;

import java.io.Serializable;

public class CatalogItem implements Serializable {
    private String itemId;
    private String name;
    private String grade;
    private double farmerPrice; // ফার্মারকে আমরা কত টাকা দেবো তার লিস্ট
    private double customerPrice; // কাস্টমার কত দামে কিনবে
    private String photoFilename; // শপের জন্য ছবি

    public CatalogItem(String itemId, String name, String grade, double farmerPrice) {
        this.itemId = itemId;
        this.name = name;
        this.grade = grade;
        this.farmerPrice = farmerPrice;
        this.customerPrice = 0.0;
        this.photoFilename = null;
    }

    public String getItemId() { return itemId; }
    public String getName() { return name; }
    public String getGrade() { return grade; }
    public double getFarmerPrice() { return farmerPrice; }
    public double getCustomerPrice() { return customerPrice; }
    public void setCustomerPrice(double customerPrice) { this.customerPrice = customerPrice; }
    public String getPhotoFilename() { return photoFilename; }
    public void setPhotoFilename(String photoFilename) { this.photoFilename = photoFilename; }

    @Override
    public String toString() {
        return name + " (Grade: " + grade + ") - Our Price: $" + farmerPrice + "/unit, Customer Price: $" + customerPrice + "/unit";
    }
}