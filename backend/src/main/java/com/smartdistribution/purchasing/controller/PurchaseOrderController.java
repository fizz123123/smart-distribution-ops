package com.smartdistribution.purchasing.controller;

import com.smartdistribution.document.service.StoredDocument;
import com.smartdistribution.masterdata.common.UnitOfMeasure;
import com.smartdistribution.purchasing.dto.request.CreateBatchDraftsRequest;
import com.smartdistribution.purchasing.dto.request.CreatePurchaseOrderRequest;
import com.smartdistribution.purchasing.dto.request.UpdatePurchaseOrderRequest;
import com.smartdistribution.purchasing.dto.response.LastPriceResponse;
import com.smartdistribution.purchasing.dto.response.PurchaseOrderDetailResponse;
import com.smartdistribution.purchasing.dto.response.PurchaseOrderSummaryResponse;
import com.smartdistribution.purchasing.entity.PurchaseOrderStatus;
import com.smartdistribution.purchasing.service.PurchaseOrderService;
import com.smartdistribution.shared.openapi.ApiTags;
import com.smartdistribution.shared.web.request.ReasonRequest;
import com.smartdistribution.shared.web.request.VersionRequest;
import com.smartdistribution.shared.web.response.PageResponse;
import com.smartdistribution.shared.web.sort.SortWhitelist;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Tag(name = ApiTags.PURCHASE_ORDER)
@RequestMapping("/api/v1/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {

    //PO 清單：預設依建立時間，新的在前；供應商不在 PO 表頭上，請用篩選
    private static final SortWhitelist PURCHASE_ORDER_SORTS = SortWhitelist.builder()
            .field("createdAt", "createdAt")
            .field("poNumber", "poNumber")
            .field("expectedArrivalDate", "expectedArrivalDate")
            .field("untaxedAmount", "untaxedAmount")
            .field("status", "status")
            .defaultSort(Sort.Direction.DESC, "createdAt")
            .build();

    private final PurchaseOrderService purchaseOrderService;

    @GetMapping
    public ResponseEntity<PageResponse<PurchaseOrderSummaryResponse>> findPurchaseOrders(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) PurchaseOrderStatus status,
            @RequestParam(required = false) Long supplierId,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(purchaseOrderService.findPurchaseOrders(
                keyword, status, supplierId, PURCHASE_ORDER_SORTS.apply(pageable)
        ));
    }

    @GetMapping("/last-price")
    public ResponseEntity<LastPriceResponse> findLastPrice(
            @RequestParam Long supplierId,
            @RequestParam Long companyItemId,
            @RequestParam UnitOfMeasure unit
    ) {
        return ResponseEntity.ok(purchaseOrderService.findLastPrice(supplierId, companyItemId, unit));
    }

    @GetMapping("/{purchaseOrderId}")
    public ResponseEntity<PurchaseOrderDetailResponse> findPurchaseOrder(@PathVariable Long purchaseOrderId) {
        return ResponseEntity.ok(purchaseOrderService.findPurchaseOrder(purchaseOrderId));
    }

    @PostMapping
    public ResponseEntity<PurchaseOrderDetailResponse> createPurchaseOrder(
            @Valid @RequestBody CreatePurchaseOrderRequest request
    ) {
        PurchaseOrderDetailResponse response = purchaseOrderService.createPurchaseOrder(request);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    //回傳這次產生的所有草稿，一家供應商一張，數量有限所以不分頁
    @PostMapping("/batch-drafts")
    public ResponseEntity<List<PurchaseOrderDetailResponse>> createBatchDrafts(
            @Valid @RequestBody CreateBatchDraftsRequest request
    ) {
        List<PurchaseOrderDetailResponse> response = purchaseOrderService.createBatchDrafts(request);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{purchaseOrderId}")
    public ResponseEntity<PurchaseOrderDetailResponse> updatePurchaseOrder(
            @PathVariable Long purchaseOrderId,
            @Valid @RequestBody UpdatePurchaseOrderRequest request
    ) {
        return ResponseEntity.ok(purchaseOrderService.updatePurchaseOrder(purchaseOrderId, request));
    }

    @PostMapping("/{purchaseOrderId}/submit")
    public ResponseEntity<PurchaseOrderDetailResponse> submitPurchaseOrder(
            @PathVariable Long purchaseOrderId,
            @Valid @RequestBody VersionRequest request
    ) {
        return ResponseEntity.ok(purchaseOrderService.submitPurchaseOrder(purchaseOrderId, request));
    }

    @PostMapping("/{purchaseOrderId}/cancel-draft")
    public ResponseEntity<PurchaseOrderDetailResponse> cancelDraft(
            @PathVariable Long purchaseOrderId,
            @Valid @RequestBody VersionRequest request
    ) {
        return ResponseEntity.ok(purchaseOrderService.cancelDraft(purchaseOrderId, request));
    }

    @PostMapping("/{purchaseOrderId}/cancel")
    public ResponseEntity<PurchaseOrderDetailResponse> cancelApproved(
            @PathVariable Long purchaseOrderId,
            @Valid @RequestBody ReasonRequest request
    ) {
        return ResponseEntity.ok(purchaseOrderService.cancelApproved(purchaseOrderId, request));
    }

    @PostMapping("/{purchaseOrderId}/close-short")
    public ResponseEntity<PurchaseOrderDetailResponse> closeShort(
            @PathVariable Long purchaseOrderId,
            @Valid @RequestBody ReasonRequest request
    ) {
        return ResponseEntity.ok(purchaseOrderService.closeShort(purchaseOrderId, request));
    }

    @GetMapping("/{purchaseOrderId}/document")
    public ResponseEntity<byte[]> downloadDocument(@PathVariable Long purchaseOrderId) {
        StoredDocument document = purchaseOrderService.downloadDocument(purchaseOrderId);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(document.fileName()).build().toString()
                )
                .body(document.content());
    }
}
