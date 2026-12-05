package com.smartdistribution.demo.plan;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.smartdistribution.masterdata.common.UnitOfMeasure;
import com.smartdistribution.masterdata.customer.entity.PaymentTerm;
import com.smartdistribution.receivable.entity.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * demo-plan.json 的內容：由規劃程式產生，欄位裡的 key 都是計畫裡的代號，不是資料庫 ID
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DemoPlan(
        Meta meta,
        List<User> users,
        List<Supplier> suppliers,
        List<Item> items,
        List<StandardPrice> standardPrices,
        List<Customer> customers,
        List<Mapping> mappings,
        List<Event> events,
        Expected expected
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Meta(LocalDate dataStart, LocalDate dataEnd, LocalDate priceEffectiveFrom, String password) {
    }

    public record User(String key, String name, String email, Set<String> roles) {
    }

    public record Supplier(
            String key,
            String name,
            String contactName,
            String phone,
            String email,
            String address,
            String createdBy,
            String approvedBy
    ) {
    }

    public record Item(
            String code,
            String name,
            UnitOfMeasure baseUnit,
            List<Conversion> conversions,
            String preferredSupplier,
            BigDecimal safetyStock,
            String createdBy,
            String approvedBy,
            String policyBy
    ) {
    }

    public record Conversion(UnitOfMeasure unit, BigDecimal factor) {
    }

    public record StandardPrice(
            String item,
            UnitOfMeasure unit,
            BigDecimal price,
            String createdBy,
            String approvedBy
    ) {
    }

    public record Customer(
            String key,
            String name,
            String contactName,
            String phone,
            String email,
            String address,
            PaymentTerm paymentTerm,
            String sales,
            String deliveryMethod,
            String createdBy,
            String approvedBy,
            String paymentTermBy
    ) {
    }

    public record Mapping(
            String customer,
            String customerItemCode,
            String item,
            List<Price> prices,
            String createdBy,
            String approvedBy
    ) {
    }

    public record Price(UnitOfMeasure unit, BigDecimal price) {
    }

    /**
     * 建好後應該看到的數字，由規劃程式算出；月份的 key 是 yyyy-MM
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Expected(
            Map<String, Long> counts,
            Map<String, BigDecimal> revenue,
            Map<String, BigDecimal> newOrders,
            Map<String, BigDecimal> cancellations,
            BigDecimal backlog,
            Map<String, BigDecimal> available,
            Map<String, String> storyKeys
    ) {
    }

    /**
     * 交易事件：檔案裡已經依執行順序排好，日期與時間都是台北時間；at 這類時間在回填日期時使用
     */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
    @JsonSubTypes({
            @JsonSubTypes.Type(value = Adjust.class, name = "ADJUST"),
            @JsonSubTypes.Type(value = SoCreate.class, name = "SO_CREATE"),
            @JsonSubTypes.Type(value = SoApprove.class, name = "SO_APPROVE"),
            @JsonSubTypes.Type(value = Cancel.class, name = "CANCEL"),
            @JsonSubTypes.Type(value = Po.class, name = "PO"),
            @JsonSubTypes.Type(value = Receipt.class, name = "RECEIPT"),
            @JsonSubTypes.Type(value = Delivery.class, name = "DO"),
            @JsonSubTypes.Type(value = ArConfirm.class, name = "AR_CONFIRM"),
            @JsonSubTypes.Type(value = Payment.class, name = "PAYMENT"),
            @JsonSubTypes.Type(value = CustomerPending.class, name = "CUSTOMER_PENDING"),
            @JsonSubTypes.Type(value = PricePending.class, name = "PRICE_PENDING")
    })
    public sealed interface Event permits Adjust, SoCreate, SoApprove, Cancel, Po, Receipt, Delivery, ArConfirm,
            Payment, CustomerPending, PricePending {

        LocalDate date();
    }

    //期初庫存或月底盤點；數量是庫存基準單位的增減量
    public record Adjust(LocalDate date, String at, String kind, String by, String reason, List<ItemQty> items)
            implements Event {
    }

    public record ItemQty(String item, BigDecimal qty) {
    }

    public record SoCreate(
            LocalDate date,
            String at,
            String key,
            String customer,
            LocalDate orderDate,
            String sales,
            LocalDate requestedDeliveryDate,
            List<SoLine> lines,
            boolean submit
    ) implements Event {
    }

    public record SoLine(
            int lineNo,
            String customerItemCode,
            BigDecimal qty,
            UnitOfMeasure unit,
            LocalDate deliveryDate
    ) {
    }

    public record SoApprove(LocalDate date, String at, String so, String by) implements Event {
    }

    //數量是 SO 明細的訂購單位
    public record Cancel(
            LocalDate date,
            String at,
            String approveAt,
            String key,
            String so,
            int lineNo,
            BigDecimal qty,
            UnitOfMeasure unit,
            String reason,
            String requestedBy,
            String approvedBy
    ) implements Event {
    }

    //approvedBy 是 null 的只送審
    public record Po(
            LocalDate date,
            String at,
            String approveAt,
            String key,
            String supplier,
            LocalDate expectedArrivalDate,
            List<PoLine> lines,
            String createdBy,
            String approvedBy
    ) implements Event {
    }

    //so、soLineNo 有值就是那筆 SO 明細的缺料採購
    public record PoLine(
            int lineNo,
            String item,
            BigDecimal qty,
            UnitOfMeasure unit,
            BigDecimal unitPrice,
            String so,
            Integer soLineNo
    ) {
    }

    public record Receipt(LocalDate date, String at, String po, String by, List<ReceiptLine> lines) implements Event {
    }

    //數量是 PO 明細的單位
    public record ReceiptLine(
            int lineNo,
            UnitOfMeasure unit,
            BigDecimal received,
            BigDecimal accepted,
            BigDecimal damaged,
            BigDecimal nonconforming,
            String reason
    ) {
    }

    //通知出貨、完成揀貨、過帳；實際量等於預計量
    public record Delivery(
            LocalDate date,
            String notifyAt,
            String readyAt,
            String postAt,
            String key,
            String so,
            LocalDate plannedShipmentDate,
            LocalDate actualShipmentDate,
            String notifiedBy,
            String warehouse,
            List<DeliveryLine> lines
    ) implements Event {
    }

    public record DeliveryLine(int soLineNo, BigDecimal qty, UnitOfMeasure unit) {
    }

    public record ArConfirm(
            LocalDate date,
            String at,
            String receivable,
            @JsonProperty("do") String deliveryOrder,
            String invoiceNumber,
            LocalDate invoiceDate,
            String by,
            BigDecimal expectedTotal
    ) implements Event {
    }

    public record Payment(
            LocalDate date,
            String at,
            String key,
            String customer,
            BigDecimal amount,
            PaymentMethod method,
            List<Allocation> allocations,
            String by
    ) implements Event {
    }

    public record Allocation(String receivable, BigDecimal amount) {
    }

    //送審中、還沒核准的新客戶
    public record CustomerPending(LocalDate date, String at, NewCustomer customer) implements Event {
    }

    public record NewCustomer(
            String key,
            String name,
            String contactName,
            String phone,
            String email,
            String address,
            String createdBy
    ) {
    }

    //送審中、還沒核准的調價
    public record PricePending(
            LocalDate date,
            String at,
            String customer,
            String customerItemCode,
            String item,
            UnitOfMeasure unit,
            BigDecimal price,
            LocalDate effectiveFrom,
            String createdBy
    ) implements Event {
    }
}
