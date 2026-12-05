package com.smartdistribution.demo.seed;

import com.smartdistribution.approval.entity.ApprovalTargetType;
import com.smartdistribution.demo.plan.DemoPlan;
import com.smartdistribution.fulfillment.dto.request.CreateDeliveryOrderRequest;
import com.smartdistribution.fulfillment.dto.request.DeliveryOrderLineRequest;
import com.smartdistribution.fulfillment.dto.request.PostDeliveryOrderRequest;
import com.smartdistribution.fulfillment.dto.request.ReadyDeliveryOrderRequest;
import com.smartdistribution.fulfillment.dto.request.ReadyLineRequest;
import com.smartdistribution.fulfillment.dto.response.DeliveryOrderDetailResponse;
import com.smartdistribution.fulfillment.service.DeliveryOrderService;
import com.smartdistribution.inventory.dto.request.AdjustmentLineRequest;
import com.smartdistribution.inventory.dto.request.PostInventoryAdjustmentRequest;
import com.smartdistribution.inventory.entity.AdjustmentReasonType;
import com.smartdistribution.inventory.service.InventoryAdjustmentService;
import com.smartdistribution.masterdata.customer.dto.request.CreateCustomerRequest;
import com.smartdistribution.masterdata.customer.dto.response.CustomerResponse;
import com.smartdistribution.masterdata.customer.service.CustomerService;
import com.smartdistribution.pricing.dto.request.CreateCustomerPriceRequest;
import com.smartdistribution.pricing.service.CustomerPriceService;
import com.smartdistribution.purchasing.dto.request.CreatePurchaseOrderRequest;
import com.smartdistribution.purchasing.dto.request.GoodsReceiptLineRequest;
import com.smartdistribution.purchasing.dto.request.PostGoodsReceiptRequest;
import com.smartdistribution.purchasing.dto.request.PurchaseOrderLineRequest;
import com.smartdistribution.purchasing.dto.response.PurchaseOrderDetailResponse;
import com.smartdistribution.purchasing.service.GoodsReceiptService;
import com.smartdistribution.purchasing.service.PurchaseOrderService;
import com.smartdistribution.receivable.dto.request.ConfirmPaymentRequest;
import com.smartdistribution.receivable.dto.request.ConfirmReceivableRequest;
import com.smartdistribution.receivable.dto.request.PaymentAllocationRequest;
import com.smartdistribution.receivable.dto.response.ReceivableDetailResponse;
import com.smartdistribution.receivable.service.PaymentService;
import com.smartdistribution.receivable.service.ReceivableService;
import com.smartdistribution.sales.dto.request.CancellationLineRequest;
import com.smartdistribution.sales.dto.request.CreateSalesOrderCancellationRequest;
import com.smartdistribution.sales.dto.request.CreateSalesOrderRequest;
import com.smartdistribution.sales.dto.request.SalesOrderLineRequest;
import com.smartdistribution.sales.dto.response.SalesOrderCancellationResponse;
import com.smartdistribution.sales.dto.response.SalesOrderDetailResponse;
import com.smartdistribution.sales.entity.DeliveryMethod;
import com.smartdistribution.sales.service.SalesOrderCancellationService;
import com.smartdistribution.sales.service.SalesOrderService;
import com.smartdistribution.shared.web.request.VersionRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 依計畫逐筆建立交易：照檔案順序執行，預留才會依核准當下的可用庫存落在計畫的位置
 */
@Slf4j
@Component
@Profile("demo-seed")
@RequiredArgsConstructor
public class TransactionSeeder {

    private final DemoActors actors;
    private final DemoRefs refs;
    private final DemoTimeline timeline;
    private final InventoryAdjustmentService adjustmentService;
    private final SalesOrderService salesOrderService;
    private final SalesOrderCancellationService cancellationService;
    private final PurchaseOrderService purchaseOrderService;
    private final GoodsReceiptService goodsReceiptService;
    private final DeliveryOrderService deliveryOrderService;
    private final ReceivableService receivableService;
    private final PaymentService paymentService;
    private final CustomerService customerService;
    private final CustomerPriceService customerPriceService;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    //SO 的交貨資料從客戶主檔帶入
    private Map<String, DemoPlan.Customer> customers;

    /**
     * 依序執行計畫裡的所有交易事件
     *
     * @param plan demo 計畫
     */
    public void seed(DemoPlan plan) {
        customers = plan.customers().stream()
                .collect(Collectors.toMap(DemoPlan.Customer::key, Function.identity()));

        YearMonth month = null;
        for (DemoPlan.Event event : plan.events()) {
            YearMonth current = YearMonth.from(event.date());
            if (!current.equals(month)) {
                log.info("交易：{}", current);
                month = current;
            }
            run(event);
        }
    }

    private void run(DemoPlan.Event event) {
        switch (event) {
            case DemoPlan.Adjust adjust -> adjust(adjust);
            case DemoPlan.SoCreate soCreate -> createSalesOrder(soCreate);
            case DemoPlan.SoApprove soApprove -> timeline.run(soApprove.date(), soApprove.at(), () -> actors.approve(
                    soApprove.by(), ApprovalTargetType.SALES_ORDER, refs.document(soApprove.so())
            ));
            case DemoPlan.Cancel cancel -> cancel(cancel);
            case DemoPlan.Po po -> createPurchaseOrder(po);
            case DemoPlan.Receipt receipt -> receive(receipt);
            case DemoPlan.Delivery delivery -> deliver(delivery);
            case DemoPlan.ArConfirm arConfirm -> confirmReceivable(arConfirm);
            case DemoPlan.Payment payment -> receivePayment(payment);
            case DemoPlan.CustomerPending pending -> submitNewCustomer(pending);
            case DemoPlan.PricePending pending -> submitNewPrice(pending);
        }
    }

    private void adjust(DemoPlan.Adjust adjust) {
        AdjustmentReasonType reasonType = "OPENING_BALANCE".equals(adjust.kind())
                ? AdjustmentReasonType.OPENING_BALANCE
                : AdjustmentReasonType.COUNT_DIFFERENCE;
        List<AdjustmentLineRequest> lines = adjust.items().stream()
                .map(line -> new AdjustmentLineRequest(refs.item(line.item()), line.qty()))
                .toList();
        timeline.at(adjust.date(), adjust.at(), () -> actors.as(adjust.by(), () -> adjustmentService.postAdjustment(
                new PostInventoryAdjustmentRequest(reasonType, adjust.reason(), lines)
        )));
    }

    private void createSalesOrder(DemoPlan.SoCreate so) {
        DemoPlan.Customer customer = customers.get(so.customer());
        DeliveryMethod method = DeliveryMethod.valueOf(customer.deliveryMethod());
        boolean delivery = method == DeliveryMethod.DELIVERY;
        List<SalesOrderLineRequest> lines = so.lines().stream()
                .map(line -> new SalesOrderLineRequest(
                        refs.mapping(so.customer(), line.customerItemCode()),
                        line.qty(),
                        line.unit(),
                        null,
                        line.deliveryDate()
                ))
                .toList();

        SalesOrderDetailResponse created = timeline.at(so.date(), so.at(), () -> actors.as(so.sales(), () -> {
            SalesOrderDetailResponse response = salesOrderService.createSalesOrder(new CreateSalesOrderRequest(
                    refs.customer(so.customer()),
                    null,
                    so.orderDate(),
                    null,
                    so.requestedDeliveryDate(),
                    method,
                    delivery ? customer.address() : null,
                    delivery ? customer.contactName() : null,
                    delivery ? customer.phone() : null,
                    null,
                    lines
            ));
            return salesOrderService.submitSalesOrder(response.id(), new VersionRequest(response.version()));
        }));

        checkNumber(so.key(), created.soNumber());
        refs.putDocument(so.key(), created.id());
        created.lines().forEach(line -> refs.putLine(so.key(), line.lineNo(), line.id()));
    }

    private void cancel(DemoPlan.Cancel cancel) {
        SalesOrderCancellationResponse submitted = timeline.at(cancel.date(), cancel.at(), () ->
                actors.as(cancel.requestedBy(), () -> {
                    SalesOrderCancellationResponse response = cancellationService.createCancellation(
                            refs.document(cancel.so()),
                            new CreateSalesOrderCancellationRequest(cancel.reason(), List.of(
                                    new CancellationLineRequest(refs.line(cancel.so(), cancel.lineNo()), cancel.qty())
                            ))
                    );
                    return cancellationService.submitCancellation(
                            response.id(), new VersionRequest(response.version())
                    );
                })
        );
        checkNumber(cancel.key(), submitted.cancellationNumber());
        refs.putDocument(cancel.key(), submitted.id());
        timeline.run(cancel.date(), cancel.approveAt(), () -> actors.approve(
                cancel.approvedBy(), ApprovalTargetType.SO_CANCELLATION, submitted.id()
        ));
    }

    private void createPurchaseOrder(DemoPlan.Po po) {
        List<PurchaseOrderLineRequest> lines = po.lines().stream()
                .map(line -> new PurchaseOrderLineRequest(
                        refs.item(line.item()),
                        line.so() == null ? null : refs.line(line.so(), line.soLineNo()),
                        line.qty(),
                        line.unit(),
                        line.unitPrice()
                ))
                .toList();

        PurchaseOrderDetailResponse submitted = timeline.at(po.date(), po.at(), () -> actors.as(po.createdBy(), () -> {
            PurchaseOrderDetailResponse response = purchaseOrderService.createPurchaseOrder(
                    new CreatePurchaseOrderRequest(refs.supplier(po.supplier()), po.expectedArrivalDate(), null, lines)
            );
            return purchaseOrderService.submitPurchaseOrder(response.id(), new VersionRequest(response.version()));
        }));

        checkNumber(po.key(), submitted.poNumber());
        refs.putDocument(po.key(), submitted.id());
        submitted.lines().forEach(line -> refs.putLine(po.key(), line.lineNo(), line.id()));

        //待核准的補貨單只送審
        if (po.approvedBy() != null) {
            timeline.run(po.date(), po.approveAt(), () -> actors.approve(
                    po.approvedBy(), ApprovalTargetType.PURCHASE_ORDER, submitted.id()
            ));
        }
    }

    private void receive(DemoPlan.Receipt receipt) {
        List<GoodsReceiptLineRequest> lines = receipt.lines().stream()
                .map(line -> new GoodsReceiptLineRequest(
                        refs.line(receipt.po(), line.lineNo()),
                        line.received(),
                        line.accepted(),
                        line.damaged(),
                        line.nonconforming(),
                        line.reason()
                ))
                .toList();
        timeline.at(receipt.date(), receipt.at(), () -> actors.as(receipt.by(), () ->
                goodsReceiptService.postGoodsReceipt(
                        refs.document(receipt.po()), new PostGoodsReceiptRequest(receipt.date(), lines)
                )
        ));
    }

    //業務通知出貨，倉管照預計量完成揀貨後過帳；過帳時系統建立應收
    private void deliver(DemoPlan.Delivery delivery) {
        List<DeliveryOrderLineRequest> lines = delivery.lines().stream()
                .map(line -> new DeliveryOrderLineRequest(refs.line(delivery.so(), line.soLineNo()), line.qty()))
                .toList();
        DeliveryOrderDetailResponse created = timeline.at(delivery.date(), delivery.notifyAt(), () ->
                actors.as(delivery.notifiedBy(), () -> deliveryOrderService.createDeliveryOrder(
                        refs.document(delivery.so()),
                        new CreateDeliveryOrderRequest(delivery.plannedShipmentDate(), null, lines)
                ))
        );
        checkNumber(delivery.key(), created.doNumber());
        refs.putDocument(delivery.key(), created.id());

        List<ReadyLineRequest> readyLines = created.lines().stream()
                .map(line -> new ReadyLineRequest(line.id(), line.plannedQuantity()))
                .toList();
        DeliveryOrderDetailResponse ready = timeline.at(delivery.date(), delivery.readyAt(), () ->
                actors.as(delivery.warehouse(), () -> deliveryOrderService.readyDeliveryOrder(
                        created.id(), new ReadyDeliveryOrderRequest(readyLines, created.version())
                ))
        );
        timeline.at(delivery.date(), delivery.postAt(), () ->
                actors.as(delivery.warehouse(), () -> deliveryOrderService.postDeliveryOrder(
                        created.id(), new PostDeliveryOrderRequest(delivery.actualShipmentDate(), ready.version())
                ))
        );

        Map<String, Object> receivable = jdbcTemplate.queryForMap(
                "SELECT id, receivable_number FROM receivable WHERE delivery_order_id = ?", created.id()
        );
        refs.putDocument((String) receivable.get("receivable_number"), ((Number) receivable.get("id")).longValue());
    }

    private void confirmReceivable(DemoPlan.ArConfirm confirm) {
        Long receivableId = refs.document(confirm.receivable());
        ReceivableDetailResponse confirmed = timeline.at(confirm.date(), confirm.at(), () ->
                actors.as(confirm.by(), () -> {
                    Long version = receivableService.findReceivable(receivableId).version();
                    return receivableService.confirmReceivable(receivableId, new ConfirmReceivableRequest(
                            confirm.invoiceNumber(), confirm.invoiceDate(), version
                    ));
                })
        );

        //金額由系統計算，和計畫不同代表單價或數量跑掉了
        if (confirmed.totalAmount().compareTo(confirm.expectedTotal()) != 0) {
            throw new IllegalStateException("%s 的含稅金額是 %s，計畫是 %s".formatted(
                    confirm.receivable(), confirmed.totalAmount().toPlainString(),
                    confirm.expectedTotal().toPlainString()
            ));
        }
    }

    private void receivePayment(DemoPlan.Payment payment) {
        List<PaymentAllocationRequest> allocations = payment.allocations().stream()
                .map(allocation -> new PaymentAllocationRequest(
                        refs.document(allocation.receivable()), allocation.amount()
                ))
                .toList();
        Long paymentId = timeline.at(payment.date(), payment.at(), () ->
                actors.as(payment.by(), () -> paymentService.confirmPayment(new ConfirmPaymentRequest(
                "demo-" + payment.key(),
                refs.customer(payment.customer()),
                payment.date(),
                payment.amount(),
                payment.method(),
                null,
                allocations
        )).payment().id()));
        refs.putDocument(payment.key(), paymentId);
    }

    private void submitNewCustomer(DemoPlan.CustomerPending pending) {
        DemoPlan.NewCustomer customer = pending.customer();
        CustomerResponse submitted = timeline.at(pending.date(), pending.at(), () ->
                actors.as(customer.createdBy(), () -> {
                    CustomerResponse response = customerService.createCustomer(new CreateCustomerRequest(
                            customer.name(), null, customer.contactName(),
                            customer.phone(), customer.email(), customer.address()
                    ));
                    return customerService.submitCustomer(response.id(), new VersionRequest(response.version()));
                })
        );
        refs.putCustomer(customer.key(), submitted.id());
    }

    //建立價格時就會送審；計畫的生效日已經過了就改成今天，API 不接受過去的生效日
    private void submitNewPrice(DemoPlan.PricePending pending) {
        LocalDate today = LocalDate.now(clock);
        LocalDate effectiveFrom = pending.effectiveFrom().isBefore(today) ? today : pending.effectiveFrom();
        timeline.at(pending.date(), pending.at(), () -> actors.as(pending.createdBy(), () ->
                customerPriceService.createPrice(new CreateCustomerPriceRequest(
                        refs.mapping(pending.customer(), pending.customerItemCode()),
                        pending.unit(),
                        pending.price(),
                        effectiveFrom,
                        null
                ))
        ));
    }

    //單號由資料庫 ID 組成；對不上代表資料庫不是新建的，或前面有單據建立失敗
    private static void checkNumber(String planned, String actual) {
        if (!planned.equals(actual)) {
            throw new IllegalStateException(
                    "單號和計畫不一致：計畫 %s，實際 %s；請先 DROP 資料庫再重建".formatted(planned, actual)
            );
        }
    }
}
