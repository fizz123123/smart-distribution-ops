package com.smartdistribution.pricing.controller;

import com.smartdistribution.pricing.dto.request.CreateCustomerPriceRequest;
import com.smartdistribution.pricing.dto.request.RevokePriceRequest;
import com.smartdistribution.pricing.dto.response.CustomerPriceResponse;
import com.smartdistribution.pricing.entity.PriceStatus;
import com.smartdistribution.pricing.service.PriceEffectiveState;
import com.smartdistribution.pricing.service.CustomerPriceService;
import com.smartdistribution.shared.openapi.ApiTags;
import com.smartdistribution.shared.web.response.PageResponse;
import com.smartdistribution.shared.web.sort.SortWhitelist;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = ApiTags.CUSTOMER_PRICE)
@RequestMapping("/api/v1/customer-prices")
@RequiredArgsConstructor
public class CustomerPriceController {

    //客戶價格歷史：預設依生效日，新的在前
    private static final SortWhitelist PRICE_SORTS = SortWhitelist.builder()
            .field("effectiveFrom", "effectiveFrom")
            .field("status", "status")
            .field("unitPriceExcludingTax", "unitPriceExcludingTax")
            .defaultSort(Sort.Direction.DESC, "effectiveFrom")
            .build();

    private final CustomerPriceService customerPriceService;

    @GetMapping
    public ResponseEntity<PageResponse<CustomerPriceResponse>> findPrices(
            @RequestParam(required = false) Long customerItemMappingId,
            @RequestParam(required = false) PriceStatus status,
            @RequestParam(required = false) PriceEffectiveState effectiveState,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        PageResponse<CustomerPriceResponse> pageResponse = customerPriceService.findPrices(
                customerItemMappingId,
                status,
                effectiveState,
                PRICE_SORTS.apply(pageable)
        );

        return ResponseEntity.ok(pageResponse);
    }

    @GetMapping("/{priceId}")
    public ResponseEntity<CustomerPriceResponse> findPrice(@PathVariable Long priceId) {
        CustomerPriceResponse response = customerPriceService.findPrice(priceId);

        return ResponseEntity.ok(response);
    }

    @PostMapping
    public ResponseEntity<CustomerPriceResponse> createPrice(
            @Valid @RequestBody CreateCustomerPriceRequest request
    ) {
        CustomerPriceResponse response = customerPriceService.createPrice(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @PostMapping("/{priceId}/revoke")
    public ResponseEntity<CustomerPriceResponse> revokePrice(
            @PathVariable Long priceId,
            @Valid @RequestBody RevokePriceRequest request
    ) {
        CustomerPriceResponse response = customerPriceService.revokePrice(priceId, request);

        return ResponseEntity.ok(response);
    }
}
