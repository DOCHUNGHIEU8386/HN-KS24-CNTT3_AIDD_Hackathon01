package com.laundrygo.dto;

public class CustomerReportRow {
  private final Long customerId;
  private final String customerName;
  private final int points;
  private final int totalOrders;
  private final int lateOrders;
  private final int totalAmount;

  public CustomerReportRow(
      Long customerId,
      String customerName,
      int points,
      int totalOrders,
      int lateOrders,
      int totalAmount) {
    this.customerId = customerId;
    this.customerName = customerName;
    this.points = points;
    this.totalOrders = totalOrders;
    this.lateOrders = lateOrders;
    this.totalAmount = totalAmount;
  }

  public Long getCustomerId() { return customerId; }
  public String getCustomerName() { return customerName; }
  public int getPoints() { return points; }
  public int getTotalOrders() { return totalOrders; }
  public int getLateOrders() { return lateOrders; }
  public int getTotalAmount() { return totalAmount; }
}
