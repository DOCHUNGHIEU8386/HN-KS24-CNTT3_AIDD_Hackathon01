package com.laundrygo.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.laundrygo.dto.PickupOrderRequest;
import com.laundrygo.exception.ApiException;
import com.laundrygo.model.*;
import com.laundrygo.repository.CustomerRepository;
import com.laundrygo.repository.LaundryOrderRepository;
import com.laundrygo.repository.RescheduleLogRepository;
import com.laundrygo.repository.ServiceTypeRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
  @Mock private LaundryOrderRepository orderRepository;
  @Mock private CustomerRepository customerRepository;
  @Mock private ServiceTypeRepository serviceTypeRepository;
  @Mock private RescheduleLogRepository rescheduleLogRepository;

  private OrderService orderService;
  private ServiceType washFold;
  private Customer customer;

  @BeforeEach
  void setUp() {
    orderService = new OrderService(
        orderRepository, customerRepository, serviceTypeRepository, rescheduleLogRepository, "2026-12-22");

    washFold = new ServiceType();
    washFold.setId(1L);
    washFold.setCode(ServiceCode.WASH_FOLD);
    washFold.setName("Wash and Fold");
    washFold.setPricePerKg(20000);
    washFold.setDailyCapacityKg(30);

    customer = new Customer();
    customer.setId(1L);
    customer.setName("Nguyen Thi Lan");
    customer.setPoints(40);
  }

  private LaundryOrder makeOrder(Long id, OrderStatus status, LocalDate washDate, int weightKg) {
    LaundryOrder o = new LaundryOrder();
    o.setId(id);
    o.setCustomer(customer);
    o.setServiceType(washFold);
    o.setWeightKg(weightKg);
    o.setWashDate(washDate);
    o.setWashFee(weightKg * washFold.getPricePerKg());
    o.setStatus(status);
    return o;
  }

  @Test
  void listOrders_invalidFilters_throw400() {
    ApiException ex1 = assertThrows(ApiException.class, () -> orderService.listOrders("BAD", null, null));
    assertEquals(HttpStatus.BAD_REQUEST, ex1.getStatus());

    ApiException ex2 = assertThrows(ApiException.class, () -> orderService.listOrders(null, "BAD_SVC", null));
    assertEquals(HttpStatus.BAD_REQUEST, ex2.getStatus());

    ApiException ex3 = assertThrows(ApiException.class, () -> orderService.listOrders(null, null, "2026-02-30"));
    assertEquals(HttpStatus.BAD_REQUEST, ex3.getStatus());
  }

  @Test
  void listOrders_combinedFilters_work() {
    LaundryOrder o1 = makeOrder(1L, OrderStatus.RECEIVED, LocalDate.of(2026, 12, 22), 5);
    LaundryOrder o2 = makeOrder(2L, OrderStatus.READY, LocalDate.of(2026, 12, 22), 5);
    when(orderRepository.findAllByOrderByIdAsc()).thenReturn(List.of(o1, o2));

    List<LaundryOrder> res = orderService.listOrders("RECEIVED", "WASH_FOLD", "2026-12-22");
    assertEquals(1, res.size());
    assertEquals(1L, res.get(0).getId());
  }

  @Test
  void markReady_pastOrToday_succeedsAndSetsDeadline() {
    LaundryOrder o = makeOrder(3L, OrderStatus.RECEIVED, LocalDate.of(2026, 12, 21), 6);
    when(orderRepository.findById(3L)).thenReturn(Optional.of(o));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    LaundryOrder saved = orderService.markReady(3L);
    assertEquals(OrderStatus.READY, saved.getStatus());
    assertEquals(LocalDate.of(2026, 12, 24), saved.getPickupDeadline());
  }

  @Test
  void markReady_futureWashDate_throws409() {
    LaundryOrder o = makeOrder(2L, OrderStatus.RECEIVED, LocalDate.of(2026, 12, 24), 3);
    when(orderRepository.findById(2L)).thenReturn(Optional.of(o));

    ApiException ex = assertThrows(ApiException.class, () -> orderService.markReady(2L));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
  }

  @Test
  void markReady_notFound_throws404_andWrongStatus_throws409() {
    when(orderRepository.findById(999L)).thenReturn(Optional.empty());
    ApiException ex404 = assertThrows(ApiException.class, () -> orderService.markReady(999L));
    assertEquals(HttpStatus.NOT_FOUND, ex404.getStatus());

    LaundryOrder readyOrder = makeOrder(12L, OrderStatus.READY, LocalDate.of(2026, 12, 20), 7);
    when(orderRepository.findById(12L)).thenReturn(Optional.of(readyOrder));
    ApiException ex409 = assertThrows(ApiException.class, () -> orderService.markReady(12L));
    assertEquals(HttpStatus.CONFLICT, ex409.getStatus());
  }

  @Test
  void reschedule_cancelledOrder_throws409() {
    LaundryOrder o = makeOrder(10L, OrderStatus.CANCELLED, LocalDate.of(2026, 12, 25), 5);
    when(orderRepository.findById(10L)).thenReturn(Optional.of(o));

    ApiException ex = assertThrows(ApiException.class, () -> orderService.rescheduleOrder(10L, "2026-12-26"));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
  }

  @Test
  void reschedule_todayOrder_throws409_andInvalidDates_throw400() {
    LaundryOrder todayOrder = makeOrder(1L, OrderStatus.RECEIVED, LocalDate.of(2026, 12, 22), 5);
    when(orderRepository.findById(1L)).thenReturn(Optional.of(todayOrder));

    ApiException exToday = assertThrows(ApiException.class, () -> orderService.rescheduleOrder(1L, "2026-12-23"));
    assertEquals(HttpStatus.CONFLICT, exToday.getStatus());

    ApiException exBadDate = assertThrows(ApiException.class, () -> orderService.rescheduleOrder(1L, "2026-02-30"));
    assertEquals(HttpStatus.BAD_REQUEST, exBadDate.getStatus());

    LaundryOrder futureOrder = makeOrder(4L, OrderStatus.RECEIVED, LocalDate.of(2026, 12, 23), 8);
    when(orderRepository.findById(4L)).thenReturn(Optional.of(futureOrder));

    ApiException exNotAfter = assertThrows(ApiException.class, () -> orderService.rescheduleOrder(4L, "2026-12-23"));
    assertEquals(HttpStatus.BAD_REQUEST, exNotAfter.getStatus());

    ApiException exOver5 = assertThrows(ApiException.class, () -> orderService.rescheduleOrder(4L, "2026-12-29"));
    assertEquals(HttpStatus.BAD_REQUEST, exOver5.getStatus());
  }

  @Test
  void reschedule_thirdTime_andCapacityExceeded_throw409() {
    LaundryOrder maxed = makeOrder(6L, OrderStatus.RECEIVED, LocalDate.of(2026, 12, 27), 2);
    maxed.setRescheduleCount(2);
    when(orderRepository.findById(6L)).thenReturn(Optional.of(maxed));

    ApiException exLimit = assertThrows(ApiException.class, () -> orderService.rescheduleOrder(6L, "2026-12-28"));
    assertEquals(HttpStatus.CONFLICT, exLimit.getStatus());

    LaundryOrder o = makeOrder(5L, OrderStatus.RECEIVED, LocalDate.of(2026, 12, 25), 4);
    LaundryOrder existing1 = makeOrder(8L, OrderStatus.RECEIVED, LocalDate.of(2026, 12, 27), 12);
    LaundryOrder existing2 = makeOrder(9L, OrderStatus.RECEIVED, LocalDate.of(2026, 12, 27), 15);
    when(orderRepository.findById(5L)).thenReturn(Optional.of(o));
    when(orderRepository.findByServiceTypeIdAndWashDateAndStatusNot(1L, LocalDate.of(2026, 12, 27), OrderStatus.CANCELLED))
        .thenReturn(List.of(existing1, existing2));

    // 12 + 15 + 4 = 31 > 30 (WASH_FOLD dailyCapacityKg)
    ApiException exCap = assertThrows(ApiException.class, () -> orderService.rescheduleOrder(5L, "2026-12-27"));
    assertEquals(HttpStatus.CONFLICT, exCap.getStatus());
  }

  @Test
  void reschedule_2daysAnd3days_feeCalculatedCorrectly_andGetDetailReturnsHistory() {
    LaundryOrder o = makeOrder(4L, OrderStatus.RECEIVED, LocalDate.of(2026, 12, 23), 5);
    when(orderRepository.findById(4L)).thenReturn(Optional.of(o));
    when(orderRepository.findByServiceTypeIdAndWashDateAndStatusNot(any(), any(), any())).thenReturn(List.of());
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    RescheduleLog log1 = new RescheduleLog();
    log1.setId(1L);
    log1.setOrderId(4L);
    log1.setFee(12000);
    when(rescheduleLogRepository.findByOrderIdOrderByIdAsc(4L)).thenReturn(List.of(log1));

    // 2 days: 6000 + 1 * 9000 = 15000
    Map<String, Object> res1 = orderService.rescheduleOrder(4L, "2026-12-25");
    assertEquals(15000, res1.get("fee"));

    // 3 days: 6000 + 2 * 9000 = 24000
    Map<String, Object> res2 = orderService.rescheduleOrder(4L, "2026-12-28");
    assertEquals(24000, res2.get("fee"));
    assertEquals(39000, ((LaundryOrder) res2.get("order")).getRescheduleFee());

    Map<String, Object> detail = orderService.getOrderDetail(4L);
    assertEquals(1, ((List<?>) detail.get("history")).size());
  }

  @Test
  void pickup_onTime_addsPoints_late_capsAtWashFee() {
    // On time
    LaundryOrder o12 = makeOrder(12L, OrderStatus.READY, LocalDate.of(2026, 12, 20), 7);
    o12.setPickupDeadline(LocalDate.of(2026, 12, 22));
    when(orderRepository.findById(12L)).thenReturn(Optional.of(o12));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    PickupOrderRequest req = new PickupOrderRequest();
    req.setPaymentMethod("CARD");
    Map<String, Object> res12 = orderService.pickupOrder(12L, req);
    assertEquals(0, ((LaundryOrder) res12.get("order")).getStorageFee());
    assertEquals(14, ((LaundryOrder) res12.get("order")).getPointsEarned());
    assertEquals(54, customer.getPoints());

    // 2 days late: 6000 + 9000 = 15000
    LaundryOrder o13 = makeOrder(13L, OrderStatus.READY, LocalDate.of(2026, 12, 18), 5);
    o13.setPickupDeadline(LocalDate.of(2026, 12, 20));
    when(orderRepository.findById(13L)).thenReturn(Optional.of(o13));
    Map<String, Object> res13 = orderService.pickupOrder(13L, req);
    assertEquals(15000, ((LaundryOrder) res13.get("order")).getStorageFee());
    assertEquals(0, ((LaundryOrder) res13.get("order")).getPointsEarned());

    // 4 days late: 6000 + 3 * 9000 = 33000
    LaundryOrder o14 = makeOrder(14L, OrderStatus.READY, LocalDate.of(2026, 12, 16), 6);
    o14.setPickupDeadline(LocalDate.of(2026, 12, 18));
    when(orderRepository.findById(14L)).thenReturn(Optional.of(o14));
    Map<String, Object> res14 = orderService.pickupOrder(14L, req);
    assertEquals(33000, ((LaundryOrder) res14.get("order")).getStorageFee());

    // 7 days late, washFee = 40000 -> capped at 40000
    LaundryOrder o15 = makeOrder(15L, OrderStatus.READY, LocalDate.of(2026, 12, 13), 2);
    o15.setPickupDeadline(LocalDate.of(2026, 12, 15));
    when(orderRepository.findById(15L)).thenReturn(Optional.of(o15));

    Map<String, Object> res15 = orderService.pickupOrder(15L, req);
    assertEquals(40000, ((LaundryOrder) res15.get("order")).getStorageFee());
    assertEquals(0, ((LaundryOrder) res15.get("order")).getPointsEarned());
  }

  @Test
  void pickup_notReady_throws409_andPartialLoss_appliesCompensation() {
    LaundryOrder received = makeOrder(1L, OrderStatus.RECEIVED, LocalDate.of(2026, 12, 22), 5);
    when(orderRepository.findById(1L)).thenReturn(Optional.of(received));
    PickupOrderRequest req = new PickupOrderRequest();
    req.setPaymentMethod("CASH");
    ApiException ex409 = assertThrows(ApiException.class, () -> orderService.pickupOrder(1L, req));
    assertEquals(HttpStatus.CONFLICT, ex409.getStatus());

    // Partial loss on late READY order: storageFee = 0, pointsEarned = 0, compensation = 2 * 20000 * 2 = 80000
    // washFee = 5 * 20000 = 100000 -> totalPayable = 100000 - 80000 = 20000
    LaundryOrder ready = makeOrder(20L, OrderStatus.READY, LocalDate.of(2026, 12, 16), 5);
    ready.setPickupDeadline(LocalDate.of(2026, 12, 18));
    when(orderRepository.findById(20L)).thenReturn(Optional.of(ready));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    PickupOrderRequest lossReq = new PickupOrderRequest();
    lossReq.setPaymentMethod("CASH");
    lossReq.setLostWeightKg(2);
    Map<String, Object> res = orderService.pickupOrder(20L, lossReq);
    LaundryOrder saved = (LaundryOrder) res.get("order");
    assertEquals(0, saved.getStorageFee());
    assertEquals(0, saved.getPointsEarned());
    assertEquals(80000, saved.getCompensationAmount());
    assertEquals(20000, res.get("totalPayable"));
  }

  @Test
  void customerReport_validRangeAndInvalidParams() {
    ApiException exInvalid = assertThrows(ApiException.class, () -> orderService.getCustomerReport("2026-12-31", "2026-12-01"));
    assertEquals(HttpStatus.BAD_REQUEST, exInvalid.getStatus());

    ApiException exBadFormat = assertThrows(ApiException.class, () -> orderService.getCustomerReport("bad", "2026-12-31"));
    assertEquals(HttpStatus.BAD_REQUEST, exBadFormat.getStatus());

    LaundryOrder picked1 = makeOrder(17L, OrderStatus.PICKED_UP, LocalDate.of(2026, 12, 10), 4);
    picked1.setPickupDeadline(LocalDate.of(2026, 12, 12));
    picked1.setPickedUpDate(LocalDate.of(2026, 12, 12));

    LaundryOrder picked2 = makeOrder(18L, OrderStatus.PICKED_UP, LocalDate.of(2026, 12, 8), 9);
    picked2.setPickupDeadline(LocalDate.of(2026, 12, 10));
    picked2.setPickedUpDate(LocalDate.of(2026, 12, 14));
    picked2.setStorageFee(33000);

    when(customerRepository.findAllByOrderByIdAsc()).thenReturn(List.of(customer));
    when(orderRepository.findByStatusAndPickedUpDateBetweenOrderByIdAsc(
        OrderStatus.PICKED_UP, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
        .thenReturn(List.of(picked1, picked2));

    Map<String, Object> report = orderService.getCustomerReport("2026-12-01", "2026-12-31");
    List<?> rows = (List<?>) report.get("customers");
    assertEquals(1, rows.size());
    com.laundrygo.dto.CustomerReportRow row = (com.laundrygo.dto.CustomerReportRow) rows.get(0);
    assertEquals(2, row.getTotalOrders());
    assertEquals(1, row.getLateOrders());
    // (4*20000) + (9*20000 + 33000) = 80000 + 213000 = 293000
    assertEquals(293000, row.getTotalAmount());
  }
}
