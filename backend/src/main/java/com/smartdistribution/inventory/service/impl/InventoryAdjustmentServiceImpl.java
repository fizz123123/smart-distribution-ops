package com.smartdistribution.inventory.service.impl;

import com.smartdistribution.inventory.dto.request.AdjustmentLineRequest;
import com.smartdistribution.inventory.dto.request.PostInventoryAdjustmentRequest;
import com.smartdistribution.inventory.dto.request.ReverseInventoryAdjustmentRequest;
import com.smartdistribution.inventory.dto.response.InventoryAdjustmentResponse;
import com.smartdistribution.inventory.entity.AdjustmentReasonType;
import com.smartdistribution.inventory.entity.InventoryAdjustment;
import com.smartdistribution.inventory.entity.InventoryAdjustmentLine;
import com.smartdistribution.inventory.entity.InventoryBalance;
import com.smartdistribution.inventory.entity.InventoryTransaction;
import com.smartdistribution.inventory.mapper.InventoryMapper;
import com.smartdistribution.inventory.repository.InventoryAdjustmentLineRepository;
import com.smartdistribution.inventory.repository.InventoryAdjustmentRepository;
import com.smartdistribution.inventory.repository.InventoryReservationRepository;
import com.smartdistribution.inventory.repository.InventoryTransactionRepository;
import com.smartdistribution.inventory.service.InventoryAdjustmentService;
import com.smartdistribution.inventory.service.InventoryBalanceLocks;
import com.smartdistribution.masterdata.companyitem.entity.CompanyItem;
import com.smartdistribution.masterdata.companyitem.repository.CompanyItemRepository;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import com.smartdistribution.shared.security.currentuser.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InventoryAdjustmentServiceImpl implements InventoryAdjustmentService {

    private final InventoryAdjustmentRepository inventoryAdjustmentRepository;
    private final InventoryAdjustmentLineRepository inventoryAdjustmentLineRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final InventoryReservationRepository inventoryReservationRepository;
    private final InventoryBalanceLocks inventoryBalanceLocks;
    private final CompanyItemRepository companyItemRepository;
    private final CurrentUserProvider currentUserProvider;
    private final InventoryMapper inventoryMapper;
    private final Clock clock;

    @Override
    @PreAuthorize("hasAnyAuthority('INVENTORY_TRANSACTION_VIEW', 'INVENTORY_ADJUSTMENT_POST')")
    public InventoryAdjustmentResponse findAdjustment(Long adjustmentId) {
        return toResponse(findAdjustmentById(adjustmentId));
    }

    @Override
    @Transactional
    @PreAuthorize("hasAuthority('INVENTORY_ADJUSTMENT_POST')")
    public InventoryAdjustmentResponse postAdjustment(PostInventoryAdjustmentRequest request) {
        Map<Long, BigDecimal> changes = toChanges(request.lines());
        Map<Long, CompanyItem> items = loadItems(changes);

        Map<Long, InventoryBalance> balances = inventoryBalanceLocks.lockInItemOrder(changes.keySet());

        if (request.reasonType() == AdjustmentReasonType.OPENING_BALANCE) {
            ensureOpeningBalanceAllowed(changes, items);
        }

        InventoryAdjustment adjustment = new InventoryAdjustment(
                request.reasonType(),
                request.description(),
                null,
                currentUserProvider.getCurrentUserId(),
                Instant.now(clock)
        );

        return post(adjustment, changes, Map.of(), items, balances);
    }

    @Override
    @Transactional
    @PreAuthorize("hasAuthority('INVENTORY_ADJUSTMENT_POST')")
    public InventoryAdjustmentResponse reverseAdjustment(
            Long adjustmentId,
            ReverseInventoryAdjustmentRequest request
    ) {
        //先鎖原調整再鎖餘額列；只有更正會鎖調整表頭，取鎖順序固定，不會和其他流程互相等待
        InventoryAdjustment original = inventoryAdjustmentRepository.findByIdForUpdate(adjustmentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVENTORY_ADJUSTMENT_NOT_FOUND));

        if (!Objects.equals(original.getVersion(), request.version())) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT);
        }

        original.ensureReversible();

        List<InventoryAdjustmentLine> originalLines =
                inventoryAdjustmentLineRepository.findAllByAdjustmentIdOrderByCompanyItemIdAsc(adjustmentId);
        List<InventoryAdjustmentLine> selectedLines = selectLines(originalLines, request.lineIds());

        //料號 → 沖銷量，以及料號 → 被沖銷的原明細；同一張調整的同一料號只會有一行
        Map<Long, BigDecimal> changes = new LinkedHashMap<>();
        Map<Long, Long> reversalOfLineIds = new LinkedHashMap<>();
        for (InventoryAdjustmentLine line : selectedLines) {
            changes.put(line.getCompanyItemId(), line.getQuantityChangeBase().negate());
            reversalOfLineIds.put(line.getCompanyItemId(), line.getId());
        }

        Map<Long, CompanyItem> items = loadItems(changes);
        Map<Long, InventoryBalance> balances = inventoryBalanceLocks.lockInItemOrder(changes.keySet());

        InventoryAdjustment reversal = new InventoryAdjustment(
                original.getReasonType(),
                "更正 " + original.getAdjustmentNumber() + "：" + request.reason().strip(),
                original.getId(),
                currentUserProvider.getCurrentUserId(),
                Instant.now(clock)
        );

        InventoryAdjustmentResponse response = post(reversal, changes, reversalOfLineIds, items, balances);

        int reversedCount = inventoryAdjustmentLineRepository.findAllByReversalOfLineIdIn(
                originalLines.stream().map(InventoryAdjustmentLine::getId).toList()
        ).size();
        original.markLinesReversed(reversedCount == originalLines.size());

        return response;
    }

    /**
     * 要沖銷的明細必須屬於這張調整、不能重複，也不能已經被沖銷過
     */
    private List<InventoryAdjustmentLine> selectLines(
            List<InventoryAdjustmentLine> originalLines,
            List<Long> lineIds
    ) {
        Map<Long, InventoryAdjustmentLine> linesById = new LinkedHashMap<>();
        for (InventoryAdjustmentLine line : originalLines) {
            linesById.put(line.getId(), line);
        }

        Set<Long> uniqueIds = new LinkedHashSet<>(lineIds);
        if (uniqueIds.size() != lineIds.size() || !linesById.keySet().containsAll(uniqueIds)) {
            throw new BusinessException(
                    ErrorCode.INVENTORY_ADJUSTMENT_LINES_INVALID,
                    "要沖銷的明細必須屬於這張調整，而且不能重複。"
            );
        }

        List<InventoryAdjustmentLine> alreadyReversed =
                inventoryAdjustmentLineRepository.findAllByReversalOfLineIdIn(uniqueIds);
        if (!alreadyReversed.isEmpty()) {
            throw new BusinessException(
                    ErrorCode.INVENTORY_ADJUSTMENT_NOT_REVERSIBLE,
                    "有明細已經被 %s 沖銷過，不能再沖銷。".formatted(
                            alreadyReversed.getFirst().getAdjustment().getAdjustmentNumber()
                    )
            );
        }

        return uniqueIds.stream().map(linesById::get).toList();
    }

    /**
     * 檢查數量後寫入調整、明細與異動，並更新餘額；呼叫前必須已鎖定所有相關餘額列
     * 任一料號不通過就丟出例外，整張調整都不會寫入
     *
     * @param reversalOfLineIds 更正單才有：料號 → 被沖銷的原明細 ID；一般調整傳空的 Map
     */
    private InventoryAdjustmentResponse post(
            InventoryAdjustment adjustment,
            Map<Long, BigDecimal> changes,
            Map<Long, Long> reversalOfLineIds,
            Map<Long, CompanyItem> items,
            Map<Long, InventoryBalance> balances
    ) {
        changes.forEach((companyItemId, change) ->
                checkQuantity(items.get(companyItemId), balances.get(companyItemId), change));

        //編號依 ID 產生，所以要先 insert 取得 id 再回填
        inventoryAdjustmentRepository.saveAndFlush(adjustment);
        adjustment.assignNumber();

        changes.forEach((companyItemId, change) -> {
            inventoryAdjustmentLineRepository.save(
                    new InventoryAdjustmentLine(adjustment, companyItemId, change, reversalOfLineIds.get(companyItemId))
            );

            inventoryTransactionRepository.save(new InventoryTransaction(
                    companyItemId,
                    change,
                    adjustment.transactionType(),
                    adjustment.getId(),
                    adjustment.getPostedBy(),
                    adjustment.getPostedAt()
            ));

            balances.get(companyItemId).change(change);
        });

        inventoryAdjustmentRepository.flush();

        return toResponse(adjustment);
    }

    //必須在鎖定之後檢查，兩人同時建立同一料號的期初時，後到的才會看到前一個人的異動
    private void ensureOpeningBalanceAllowed(Map<Long, BigDecimal> changes, Map<Long, CompanyItem> items) {
        for (Map.Entry<Long, BigDecimal> entry : changes.entrySet()) {
            Long companyItemId = entry.getKey();
            String itemCode = items.get(companyItemId).getItemCode();

            if (entry.getValue().signum() < 0) {
                throw new BusinessException(
                        ErrorCode.INVENTORY_OPENING_BALANCE_NOT_ALLOWED,
                        itemCode + " 的期初庫存必須是正數。"
                );
            }

            if (inventoryTransactionRepository.existsByCompanyItemId(companyItemId)
                    || inventoryReservationRepository.existsByCompanyItemId(companyItemId)) {
                throw new BusinessException(
                        ErrorCode.INVENTORY_OPENING_BALANCE_NOT_ALLOWED,
                        itemCode + " 已有庫存異動或預留，不能建立期初庫存。"
                );
            }
        }
    }

    //調整後實體數量不得小於 0；調減不得讓實體數量低於有效預留
    private void checkQuantity(CompanyItem item, InventoryBalance balance, BigDecimal change) {
        BigDecimal newOnHandQty = balance.getOnHandQty().add(change);

        if (newOnHandQty.signum() < 0) {
            throw new BusinessException(
                    ErrorCode.INVENTORY_INSUFFICIENT,
                    "%s 調整後可出貨實體數量會小於 0（目前 %s）。".formatted(
                            item.getItemCode(),
                            balance.getOnHandQty().stripTrailingZeros().toPlainString()
                    )
            );
        }

        if (change.signum() > 0) {
            return;
        }

        BigDecimal reservedQty = balance.getReservedQty();
        if (newOnHandQty.compareTo(reservedQty) < 0) {
            List<String> salesOrderNumbers =
                    inventoryReservationRepository.findOpenSalesOrderNumbers(item.getId());

            throw new BusinessException(
                    ErrorCode.INVENTORY_RESERVATION_WOULD_BE_BREACHED,
                    "%s 調減後會低於已預留的 %s，受影響的 SO：%s。".formatted(
                            item.getItemCode(),
                            reservedQty.stripTrailingZeros().toPlainString(),
                            String.join("、", salesOrderNumbers)
                    )
            );
        }
    }

    //轉成 "料號 → 增減量"；同一料號重複或數量為 0 都視為輸入錯誤
    private Map<Long, BigDecimal> toChanges(List<AdjustmentLineRequest> lines) {
        Map<Long, BigDecimal> changes = new LinkedHashMap<>();

        for (AdjustmentLineRequest line : lines) {
            Long companyItemId = line.companyItemId();
            BigDecimal quantityChange = line.quantityChangeBase();

            if (quantityChange.signum() == 0) {
                throw new BusinessException(
                        ErrorCode.INVENTORY_ADJUSTMENT_LINES_INVALID,
                        "調整數量不可為 0。"
                );
            }

            if (changes.containsKey(companyItemId)) {
                throw new BusinessException(
                        ErrorCode.INVENTORY_ADJUSTMENT_LINES_INVALID,
                        "同一張調整的同一料號只能出現一次。"
                );
            }

            changes.put(companyItemId, quantityChange);
        }

        return changes;
    }

    //料號必須存在，數量的小數位不得超過庫存基準單位允許的位數
    private Map<Long, CompanyItem> loadItems(Map<Long, BigDecimal> changes) {
        Map<Long, CompanyItem> items = new LinkedHashMap<>();

        for (CompanyItem item : companyItemRepository.findAllById(changes.keySet())) {
            items.put(item.getId(), item);
        }

        if (items.size() != changes.size()) {
            throw new BusinessException(ErrorCode.COMPANY_ITEM_NOT_FOUND);
        }

        changes.forEach((companyItemId, change) -> {
            CompanyItem item = items.get(companyItemId);
            int allowedScale = item.getBaseUnit().getDecimalPlaces();

            if (change.stripTrailingZeros().scale() > allowedScale) {
                throw new BusinessException(
                        ErrorCode.INVENTORY_ADJUSTMENT_LINES_INVALID,
                        "%s 的單位「%s」最多 %d 位小數。".formatted(
                                item.getItemCode(),
                                item.getBaseUnit().getDisplayName(),
                                allowedScale
                        )
                );
            }
        });

        return items;
    }

    private InventoryAdjustment findAdjustmentById(Long adjustmentId) {
        return inventoryAdjustmentRepository.findById(adjustmentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVENTORY_ADJUSTMENT_NOT_FOUND));
    }

    private InventoryAdjustmentResponse toResponse(InventoryAdjustment adjustment) {
        List<InventoryAdjustmentLine> lines =
                inventoryAdjustmentLineRepository.findAllByAdjustmentIdOrderByCompanyItemIdAsc(adjustment.getId());

        Map<Long, InventoryAdjustmentLine> reversedBy = new HashMap<>();
        for (InventoryAdjustmentLine reversalLine : inventoryAdjustmentLineRepository.findAllByReversalOfLineIdIn(
                lines.stream().map(InventoryAdjustmentLine::getId).toList()
        )) {
            reversedBy.put(reversalLine.getReversalOfLineId(), reversalLine);
        }

        return inventoryMapper.toAdjustmentResponse(adjustment, lines, reversedBy);
    }
}
