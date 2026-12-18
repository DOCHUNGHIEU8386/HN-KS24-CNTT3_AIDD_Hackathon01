import { useEffect, useState } from "react";
import {
  createOrder,
  fetchCustomerReport,
  fetchCustomers,
  fetchHealth,
  fetchOrderDetail,
  fetchOrders,
  fetchServiceTypes,
  markOrderReady,
  pickupOrder,
  rescheduleOrder,
} from "./api/ordersApi";

const INITIAL_FORM = {
  customerId: "1",
  serviceType: "WASH_FOLD",
  weightKg: "3",
  washDate: "2026-12-28",
};

const STATUS_LABELS = {
  RECEIVED: "Đã nhận đồ",
  READY: "Giặt xong",
  PICKED_UP: "Khách đã lấy",
  CANCELLED: "Đã huỷ",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} VND`;

export default function App() {
  const [tab, setTab] = useState("orders");
  const [today, setToday] = useState("...");
  const [serviceTypes, setServiceTypes] = useState([]);
  const [customers, setCustomers] = useState([]);
  const [orders, setOrders] = useState([]);
  const [form, setForm] = useState(INITIAL_FORM);
  const [filters, setFilters] = useState({ status: "", serviceType: "", washDate: "" });
  const [banner, setBanner] = useState(null);

  // Modals state
  const [rescheduleModal, setRescheduleModal] = useState(null); // { order, newWashDate }
  const [historyModal, setHistoryModal] = useState(null); // { order, history }
  const [pickupModal, setPickupModal] = useState(null); // { order, paymentMethod, lostWeightKg }

  // Report state
  const [reportRange, setReportRange] = useState({ from: "2026-12-01", to: "2026-12-31" });
  const [reportRows, setReportRows] = useState([]);

  async function refreshList(nextFilters = filters) {
    try {
      const [healthData, ordersData] = await Promise.all([fetchHealth(), fetchOrders(nextFilters)]);
      setToday(healthData.today);
      setOrders(ordersData.orders);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function refreshCatalog() {
    const [serviceData, customerData] = await Promise.all([fetchServiceTypes(), fetchCustomers()]);
    setServiceTypes(serviceData.serviceTypes);
    setCustomers(customerData.customers);
  }

  useEffect(() => {
    refreshList();
    refreshCatalog().catch((err) => setBanner({ type: "err", text: err.message }));
  }, []);

  async function handleCreate(event) {
    event.preventDefault();
    try {
      const payload = { ...form, customerId: Number(form.customerId), weightKg: Number(form.weightKg) };
      const data = await createOrder(payload);
      setBanner({ type: "ok", text: `Đã tạo đơn #${data.order.id}` });
      setForm(INITIAL_FORM);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshList(next);
  }

  async function handleMarkReady(order) {
    try {
      const data = await markOrderReady(order.id);
      setBanner({
        type: "ok",
        text: `Đơn #${order.id} đã chuyển sang Giặt xong (Hạn lấy: ${data.order.pickupDeadline})`,
      });
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleRescheduleSubmit(event) {
    event.preventDefault();
    try {
      const data = await rescheduleOrder(rescheduleModal.order.id, rescheduleModal.newWashDate);
      setBanner({
        type: "ok",
        text: `Đã dời đơn #${data.order.id} sang ${data.order.washDate} (Phí giữ đồ: ${money(data.fee)})`,
      });
      setRescheduleModal(null);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleViewHistory(order) {
    try {
      const data = await fetchOrderDetail(order.id);
      setHistoryModal({ order: data.order, history: data.history || [] });
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handlePickupSubmit(event) {
    event.preventDefault();
    try {
      const payload = {
        paymentMethod: pickupModal.paymentMethod,
        lostWeightKg: Number(pickupModal.lostWeightKg || 0),
      };
      const data = await pickupOrder(pickupModal.order.id, payload);
      const o = data.order;
      setBanner({
        type: "ok",
        text: `Đơn #${o.id} đã lấy (${o.paymentMethod}). Tổng thanh toán: ${money(data.totalPayable)}, phí lưu kho: ${money(o.storageFee)}, điểm thưởng: +${o.pointsEarned}`,
      });
      setPickupModal(null);
      await Promise.all([refreshList(), refreshCatalog()]);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleLoadReport(event) {
    if (event) event.preventDefault();
    try {
      const data = await fetchCustomerReport(reportRange);
      setReportRows(data.customers || []);
      setBanner({ type: "ok", text: `Đã tải báo cáo từ ${data.from} đến ${data.to}` });
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  return (
    <div>
      <h1>LaundryGo</h1>
      <div className="meta">Quản lý đơn giặt là · Ngày hệ thống: {today}</div>

      <div className="tabs">
        <button type="button" className={tab === "orders" ? "" : "secondary"} onClick={() => setTab("orders")}>
          Danh sách đơn hàng
        </button>
        <button
          type="button"
          className={tab === "report" ? "" : "secondary"}
          onClick={() => {
            setTab("report");
            handleLoadReport();
          }}
        >
          Báo cáo khách hàng
        </button>
      </div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      {tab === "orders" && (
        <>
          <div className="card">
            <h3>Tạo đơn giặt</h3>
            <form className="form-grid" onSubmit={handleCreate}>
              <select value={form.customerId} onChange={(e) => setForm({ ...form, customerId: e.target.value })}>
                {customers.map((customer) => (
                  <option key={customer.id} value={customer.id}>
                    {customer.name} ({customer.points} điểm)
                  </option>
                ))}
              </select>
              <select value={form.serviceType} onChange={(e) => setForm({ ...form, serviceType: e.target.value })}>
                {serviceTypes.map((service) => (
                  <option key={service.id} value={service.code}>
                    {service.name} ({money(service.pricePerKg)}/kg)
                  </option>
                ))}
              </select>
              <label>
                Số kg{" "}
                <input
                  type="number"
                  min="1"
                  max="20"
                  value={form.weightKg}
                  onChange={(e) => setForm({ ...form, weightKg: e.target.value })}
                />
              </label>
              <label>
                Ngày giặt{" "}
                <input
                  type="date"
                  value={form.washDate}
                  onChange={(e) => setForm({ ...form, washDate: e.target.value })}
                />
              </label>
              <span />
              <button type="submit">Tạo đơn</button>
            </form>
          </div>

          <div className="card">
            <div className="filter-row">
              <select value={filters.serviceType} onChange={(e) => changeFilter("serviceType", e.target.value)}>
                <option value="">Tất cả dịch vụ</option>
                {serviceTypes.map((service) => (
                  <option key={service.id} value={service.code}>
                    {service.name}
                  </option>
                ))}
              </select>
              <select value={filters.status} onChange={(e) => changeFilter("status", e.target.value)}>
                <option value="">Tất cả trạng thái</option>
                {Object.entries(STATUS_LABELS).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
              <label>
                Ngày giặt{" "}
                <input
                  type="date"
                  value={filters.washDate}
                  onChange={(e) => changeFilter("washDate", e.target.value)}
                />
              </label>
              {(filters.status || filters.serviceType || filters.washDate) && (
                <button
                  type="button"
                  className="secondary sm"
                  onClick={() => {
                    const cleared = { status: "", serviceType: "", washDate: "" };
                    setFilters(cleared);
                    refreshList(cleared);
                  }}
                >
                  Xoá lọc
                </button>
              )}
            </div>
            <table>
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Khách</th>
                  <th>Dịch vụ</th>
                  <th>Kg</th>
                  <th>Ngày giặt</th>
                  <th>Tiền giặt</th>
                  <th>Phí dời / Lưu kho</th>
                  <th>Hạn lấy</th>
                  <th>Trạng thái</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {orders.map((order) => (
                  <tr key={order.id}>
                    <td>{order.id}</td>
                    <td>{order.customer?.name}</td>
                    <td>{order.serviceType?.name}</td>
                    <td>{order.weightKg}</td>
                    <td>{order.washDate}</td>
                    <td>{money(order.washFee)}</td>
                    <td>
                      {money(order.rescheduleFee)} / {money(order.storageFee)}
                    </td>
                    <td>{order.pickupDeadline || ""}</td>
                    <td>
                      {STATUS_LABELS[order.status] || order.status}
                      {order.paymentMethod ? ` (${order.paymentMethod})` : ""}
                    </td>
                    <td className="actions-cell">
                      {order.status === "RECEIVED" && (
                        <>
                          <button type="button" className="sm" onClick={() => handleMarkReady(order)}>
                            Giặt xong
                          </button>
                          <button
                            type="button"
                            className="sm warn"
                            onClick={() => setRescheduleModal({ order, newWashDate: order.washDate })}
                          >
                            Dời lịch
                          </button>
                        </>
                      )}
                      {order.status === "READY" && (
                        <button
                          type="button"
                          className="sm"
                          onClick={() => setPickupModal({ order, paymentMethod: "CASH", lostWeightKg: 0 })}
                        >
                          Khách lấy đồ
                        </button>
                      )}
                      <button type="button" className="sm secondary" onClick={() => handleViewHistory(order)}>
                        Lịch sử
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}

      {tab === "report" && (
        <div className="card">
          <h3>Báo cáo theo khách hàng</h3>
          <form className="filter-row" onSubmit={handleLoadReport}>
            <label>
              Từ ngày{" "}
              <input
                type="date"
                value={reportRange.from}
                onChange={(e) => setReportRange({ ...reportRange, from: e.target.value })}
              />
            </label>
            <label>
              Đến ngày{" "}
              <input
                type="date"
                value={reportRange.to}
                onChange={(e) => setReportRange({ ...reportRange, to: e.target.value })}
              />
            </label>
            <button type="submit">Xem báo cáo</button>
          </form>
          <table>
            <thead>
              <tr>
                <th>ID</th>
                <th>Khách hàng</th>
                <th>Điểm hiện tại</th>
                <th>Số đơn đã lấy</th>
                <th>Số đơn trễ</th>
                <th>Tổng tiền</th>
              </tr>
            </thead>
            <tbody>
              {reportRows.map((row) => (
                <tr key={row.customerId}>
                  <td>{row.customerId}</td>
                  <td>{row.customerName}</td>
                  <td>{row.points}</td>
                  <td>{row.totalOrders}</td>
                  <td>{row.lateOrders}</td>
                  <td>{money(row.totalAmount)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {rescheduleModal && (
        <div className="modal-backdrop">
          <div className="modal">
            <h3>Dời lịch đơn #{rescheduleModal.order.id}</h3>
            <p className="meta">
              Ngày giặt hiện tại: {rescheduleModal.order.washDate} · Đã dời:{" "}
              {rescheduleModal.order.rescheduleCount}/2 lần
            </p>
            <form className="stack" onSubmit={handleRescheduleSubmit}>
              <label>
                Ngày giặt mới{" "}
                <input
                  type="date"
                  value={rescheduleModal.newWashDate}
                  onChange={(e) => setRescheduleModal({ ...rescheduleModal, newWashDate: e.target.value })}
                />
              </label>
              <div className="modal-actions">
                <button type="button" className="secondary" onClick={() => setRescheduleModal(null)}>
                  Đóng
                </button>
                <button type="submit">Xác nhận dời lịch</button>
              </div>
            </form>
          </div>
        </div>
      )}

      {historyModal && (
        <div className="modal-backdrop">
          <div className="modal">
            <h3>Lịch sử dời lịch đơn #{historyModal.order.id}</h3>
            {historyModal.history.length === 0 ? (
              <p>Đơn hàng chưa có lần dời lịch nào.</p>
            ) : (
              <table>
                <thead>
                  <tr>
                    <th>Ngày cũ</th>
                    <th>Ngày mới</th>
                    <th>Số ngày</th>
                    <th>Phí giữ đồ</th>
                    <th>Ngày tạo</th>
                  </tr>
                </thead>
                <tbody>
                  {historyModal.history.map((item) => (
                    <tr key={item.id}>
                      <td>{item.oldWashDate}</td>
                      <td>{item.newWashDate}</td>
                      <td>{item.movedDays}</td>
                      <td>{money(item.fee)}</td>
                      <td>{item.createdAt}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
            <div className="modal-actions">
              <button type="button" className="secondary" onClick={() => setHistoryModal(null)}>
                Đóng
              </button>
            </div>
          </div>
        </div>
      )}

      {pickupModal && (
        <div className="modal-backdrop">
          <div className="modal">
            <h3>Khách lấy đồ – Đơn #{pickupModal.order.id}</h3>
            <p className="meta">
              Khách: {pickupModal.order.customer?.name} · Hạn lấy: {pickupModal.order.pickupDeadline} · Tiền giặt:{" "}
              {money(pickupModal.order.washFee)}
            </p>
            <form className="stack" onSubmit={handlePickupSubmit}>
              <label>
                Phương thức thanh toán{" "}
                <select
                  value={pickupModal.paymentMethod}
                  onChange={(e) => setPickupModal({ ...pickupModal, paymentMethod: e.target.value })}
                >
                  <option value="CASH">Tiền mặt (CASH)</option>
                  <option value="CARD">Thẻ (CARD)</option>
                </select>
              </label>
              <label>
                Số kg thất lạc một phần (0 nếu đủ đồ){" "}
                <input
                  type="number"
                  min="0"
                  max={pickupModal.order.weightKg}
                  value={pickupModal.lostWeightKg}
                  onChange={(e) => setPickupModal({ ...pickupModal, lostWeightKg: e.target.value })}
                />
              </label>
              <div className="modal-actions">
                <button type="button" className="secondary" onClick={() => setPickupModal(null)}>
                  Đóng
                </button>
                <button type="submit">Xác nhận lấy đồ</button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
