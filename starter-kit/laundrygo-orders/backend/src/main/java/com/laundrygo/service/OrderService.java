package com.laundrygo.service;

import com.laundrygo.dto.CreateOrderRequest;
import com.laundrygo.dto.CustomerReportRow;
import com.laundrygo.dto.PickupOrderRequest;
import com.laundrygo.exception.ApiException;
import com.laundrygo.model.Customer;
import com.laundrygo.model.LaundryOrder;
import com.laundrygo.model.OrderStatus;
import com.laundrygo.model.PaymentMethod;
import com.laundrygo.model.RescheduleLog;
import com.laundrygo.model.ServiceCode;
import com.laundrygo.model.ServiceType;
import com.laundrygo.repository.CustomerRepository;
import com.laundrygo.repository.LaundryOrderRepository;
import com.laundrygo.repository.RescheduleLogRepository;
import com.laundrygo.repository.ServiceTypeRepository;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {
  public static final int MIN_WEIGHT_KG = 1;
  public static final int MAX_WEIGHT_KG = 20;
  public static final int MAX_RESCHEDULE_COUNT = 2;
  public static final int MAX_MOVED_DAYS = 5;
  public static final int LOW_FEE_DAYS = 1;
  public static final int LOW_DAILY_HOLDING_FEE = 6000;
  public static final int HIGH_DAILY_HOLDING_FEE = 9000;
  public static final int FREE_PICKUP_DAYS = 2;
  public static final int POINTS_UNIT_VND = 10000;
  public static final int PARTIAL_LOSS_COMPENSATION_MULTIPLIER = 2;

  private final LaundryOrderRepository orderRepository;
  private final CustomerRepository customerRepository;
  private final ServiceTypeRepository serviceTypeRepository;
  private final RescheduleLogRepository rescheduleLogRepository;
  private final String configuredToday;

  public OrderService(
      LaundryOrderRepository orderRepository,
      CustomerRepository customerRepository,
      ServiceTypeRepository serviceTypeRepository,
      RescheduleLogRepository rescheduleLogRepository,
      @Value("${laundrygo.today:2026-12-22}") String configuredToday) {
    this.orderRepository = orderRepository;
    this.customerRepository = customerRepository;
    this.serviceTypeRepository = serviceTypeRepository;
    this.rescheduleLogRepository = rescheduleLogRepository;
    this.configuredToday = configuredToday;
  }

  public LocalDate getToday() {
    return LocalDate.parse(configuredToday);
  }

  public LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || !rawDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM-DD date");
    }
    try {
      return LocalDate.parse(rawDate);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid calendar date");
    }
  }

  public List<ServiceType> listServiceTypes() {
    return serviceTypeRepository.findAllByOrderByIdAsc();
  }

  public List<Customer> listCustomers() {
    return customerRepository.findAllByOrderByIdAsc();
  }

  public List<LaundryOrder> listOrders(String statusFilter, String serviceTypeFilter, String washDateFilter) {
    OrderStatus status = null;
    if (statusFilter != null && !statusFilter.isEmpty()) {
      try {
        status = OrderStatus.valueOf(statusFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid status filter");
      }
    }
    ServiceCode serviceCode = null;
    if (serviceTypeFilter != null && !serviceTypeFilter.isEmpty()) {
      try {
        serviceCode = ServiceCode.valueOf(serviceTypeFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid serviceType filter");
      }
    }
    LocalDate washDate = null;
    if (washDateFilter != null && !washDateFilter.isEmpty()) {
      washDate = parseStrictDate(washDateFilter, "washDate");
    }

    List<LaundryOrder> orders = orderRepository.findAllByOrderByIdAsc();
    if (status != null) {
      final OrderStatus targetStatus = status;
      orders = orders.stream().filter(o -> o.getStatus() == targetStatus).toList();
    }
    if (serviceCode != null) {
      final ServiceCode targetCode = serviceCode;
      orders = orders.stream().filter(o -> o.getServiceType().getCode() == targetCode).toList();
    }
    if (washDate != null) {
      final LocalDate targetDate = washDate;
      orders = orders.stream().filter(o -> o.getWashDate().equals(targetDate)).toList();
    }
    return orders;
  }

  private LaundryOrder findOrder(Long orderId) {
    return orderRepository.findById(orderId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));
  }

  public Map<String, Object> getOrderDetail(Long orderId) {
    LaundryOrder order = findOrder(orderId);
    List<RescheduleLog> history = rescheduleLogRepository.findByOrderIdOrderByIdAsc(orderId);
    return Map.of("order", order, "history", history);
  }

  /** Kilograms already booked for one service type on one wash day. CANCELLED orders do not use machines. */
  private int bookedKg(Long serviceTypeId, LocalDate washDate, Long ignoredOrderId) {
    return orderRepository.findByServiceTypeIdAndWashDateAndStatusNot(serviceTypeId, washDate, OrderStatus.CANCELLED)
        .stream()
        .filter(other -> !other.getId().equals(ignoredOrderId))
        .mapToInt(LaundryOrder::getWeightKg)
        .sum();
  }

  private boolean exceedsCapacity(ServiceType serviceType, LocalDate washDate, int weightKg, Long ignoredOrderId) {
    return bookedKg(serviceType.getId(), washDate, ignoredOrderId) + weightKg > serviceType.getDailyCapacityKg();
  }

  public LaundryOrder createOrder(CreateOrderRequest request) {
    if (request == null || request.getCustomerId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "customerId is required");
    }
    ServiceCode code;
    try {
      code = ServiceCode.valueOf(String.valueOf(request.getServiceType()));
    } catch (IllegalArgumentException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "serviceType must be WASH_FOLD, DRY_CLEAN or BEDDING");
    }
    Integer weightKg = request.getWeightKg();
    if (weightKg == null || weightKg < MIN_WEIGHT_KG || weightKg > MAX_WEIGHT_KG) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "weightKg must be a whole number from 1 to 20");
    }
    LocalDate washDate = parseStrictDate(request.getWashDate(), "washDate");
    if (washDate.isBefore(getToday())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "washDate cannot be in the past");
    }
    Customer customer = customerRepository.findById(request.getCustomerId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Customer not found"));
    ServiceType serviceType = serviceTypeRepository.findByCode(code)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Service type not found"));
    if (exceedsCapacity(serviceType, washDate, weightKg, -1L)) {
      throw new ApiException(HttpStatus.CONFLICT, "Daily machine capacity of this service is full on that day");
    }

    LaundryOrder order = new LaundryOrder();
    order.setCustomer(customer);
    order.setServiceType(serviceType);
    order.setWeightKg(weightKg);
    order.setWashDate(washDate);
    order.setWashFee(weightKg * serviceType.getPricePerKg());
    order.setStatus(OrderStatus.RECEIVED);
    return orderRepository.save(order);
  }

  public LaundryOrder markReady(Long orderId) {
    LaundryOrder order = findOrder(orderId);
    if (order.getStatus() != OrderStatus.RECEIVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only RECEIVED orders can be marked ready");
    }
    LocalDate today = getToday();
    if (order.getWashDate().isAfter(today)) {
      throw new ApiException(HttpStatus.CONFLICT, "Order cannot be marked ready before its wash date");
    }
    order.setStatus(OrderStatus.READY);
    order.setPickupDeadline(today.plusDays(FREE_PICKUP_DAYS));
    return orderRepository.save(order);
  }

  @Transactional
  public Map<String, Object> rescheduleOrder(Long orderId, String rawNewWashDate) {
    LocalDate newWashDate = parseStrictDate(rawNewWashDate, "newWashDate");
    LaundryOrder order = findOrder(orderId);
    if (order.getStatus() != OrderStatus.RECEIVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only RECEIVED orders can be rescheduled");
    }
    LocalDate today = getToday();
    LocalDate oldWashDate = order.getWashDate();
    if (!oldWashDate.isAfter(today)) {
      throw new ApiException(HttpStatus.CONFLICT, "The wash date is today or has passed; it cannot be moved");
    }
    if (!newWashDate.isAfter(oldWashDate)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newWashDate must be after the current washDate");
    }
    int movedDays = (int) ChronoUnit.DAYS.between(oldWashDate, newWashDate);
    if (movedDays > MAX_MOVED_DAYS) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "One reschedule moves the wash date by at most 5 days");
    }
    if (order.getRescheduleCount() >= MAX_RESCHEDULE_COUNT) {
      throw new ApiException(HttpStatus.CONFLICT, "Maximum reschedule limit (2) reached");
    }
    if (exceedsCapacity(order.getServiceType(), newWashDate, order.getWeightKg(), order.getId())) {
      throw new ApiException(HttpStatus.CONFLICT, "Daily machine capacity of this service is full on the new day");
    }

    int lowDays = Math.min(movedDays, LOW_FEE_DAYS);
    int highDays = Math.max(0, movedDays - LOW_FEE_DAYS);
    int fee = lowDays * LOW_DAILY_HOLDING_FEE + highDays * HIGH_DAILY_HOLDING_FEE;

    order.setWashDate(newWashDate);
    order.setRescheduleCount(order.getRescheduleCount() + 1);
    order.setRescheduleFee(order.getRescheduleFee() + fee);
    LaundryOrder saved = orderRepository.save(order);

    RescheduleLog log = new RescheduleLog();
    log.setOrderId(orderId);
    log.setOldWashDate(oldWashDate);
    log.setNewWashDate(newWashDate);
    log.setMovedDays(movedDays);
    log.setFee(fee);
    log.setCreatedAt(today);
    rescheduleLogRepository.save(log);

    List<RescheduleLog> history = rescheduleLogRepository.findByOrderIdOrderByIdAsc(orderId);
    return Map.of("order", saved, "fee", fee, "history", history);
  }

  @Transactional
  public Map<String, Object> pickupOrder(Long orderId, PickupOrderRequest request) {
    if (request == null || request.getPaymentMethod() == null || request.getPaymentMethod().isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "paymentMethod must be CASH or CARD");
    }
    PaymentMethod paymentMethod;
    try {
      paymentMethod = PaymentMethod.valueOf(request.getPaymentMethod());
    } catch (IllegalArgumentException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "paymentMethod must be CASH or CARD");
    }
    int lostWeightKg = request.getLostWeightKg() != null ? request.getLostWeightKg() : 0;

    LaundryOrder order = findOrder(orderId);
    if (lostWeightKg < 0 || lostWeightKg > order.getWeightKg()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "lostWeightKg must be between 0 and order weightKg");
    }
    if (order.getStatus() != OrderStatus.READY) {
      throw new ApiException(HttpStatus.CONFLICT, "Only READY orders can be picked up");
    }

    LocalDate today = getToday();
    int storageFee = 0;
    int pointsEarned = 0;
    int compensationAmount = 0;

    if (lostWeightKg > 0) {
      compensationAmount = lostWeightKg * order.getServiceType().getPricePerKg() * PARTIAL_LOSS_COMPENSATION_MULTIPLIER;
    } else {
      long lateDays = order.getPickupDeadline() != null
          ? Math.max(0, ChronoUnit.DAYS.between(order.getPickupDeadline(), today))
          : 0;
      if (lateDays == 0) {
        pointsEarned = order.getWashFee() / POINTS_UNIT_VND;
        Customer customer = order.getCustomer();
        customer.setPoints(customer.getPoints() + pointsEarned);
        customerRepository.save(customer);
      } else {
        int rawStorageFee = LOW_DAILY_HOLDING_FEE + (int) (lateDays - 1) * HIGH_DAILY_HOLDING_FEE;
        storageFee = Math.min(rawStorageFee, order.getWashFee());
      }
    }

    order.setStatus(OrderStatus.PICKED_UP);
    order.setPickedUpDate(today);
    order.setStorageFee(storageFee);
    order.setPointsEarned(pointsEarned);
    order.setPaymentMethod(paymentMethod);
    order.setLostWeightKg(lostWeightKg);
    order.setCompensationAmount(compensationAmount);
    LaundryOrder saved = orderRepository.save(order);

    int totalPayable = Math.max(0, saved.getWashFee() + saved.getRescheduleFee() + storageFee - compensationAmount);
    return Map.of("order", saved, "totalPayable", totalPayable);
  }

  public Map<String, Object> getCustomerReport(String rawFrom, String rawTo) {
    LocalDate from = parseStrictDate(rawFrom, "from");
    LocalDate to = parseStrictDate(rawTo, "to");
    if (from.isAfter(to)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "from must not be after to");
    }

    List<Customer> customers = customerRepository.findAllByOrderByIdAsc();
    List<LaundryOrder> pickedOrders = orderRepository.findByStatusAndPickedUpDateBetweenOrderByIdAsc(
        OrderStatus.PICKED_UP, from, to);

    Map<Long, List<LaundryOrder>> ordersByCustomer = new HashMap<>();
    for (LaundryOrder order : pickedOrders) {
      ordersByCustomer
          .computeIfAbsent(order.getCustomer().getId(), ignored -> new ArrayList<>())
          .add(order);
    }

    List<CustomerReportRow> rows = new ArrayList<>();
    for (Customer customer : customers) {
      List<LaundryOrder> list = ordersByCustomer.getOrDefault(customer.getId(), List.of());
      int totalOrders = list.size();
      int lateOrders = 0;
      int totalAmount = 0;
      for (LaundryOrder o : list) {
        if (o.getPickupDeadline() != null && o.getPickedUpDate() != null
            && o.getPickedUpDate().isAfter(o.getPickupDeadline())) {
          lateOrders++;
        }
        int orderPayable = Math.max(0, o.getWashFee() + o.getRescheduleFee() + o.getStorageFee() - o.getCompensationAmount());
        totalAmount += orderPayable;
      }
      rows.add(new CustomerReportRow(
          customer.getId(),
          customer.getName(),
          customer.getPoints(),
          totalOrders,
          lateOrders,
          totalAmount));
    }
    return Map.of("from", from.toString(), "to", to.toString(), "customers", rows);
  }
}
