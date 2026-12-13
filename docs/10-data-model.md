# 邏輯資料模型

> 文件版本：v1.0  
> 建立日期：2026-10-04  
> 最後更新：2026-12-06  
> 文件定位：依已確認的產品需求、業務流程、領域規則與決策紀錄，定義核心資料實體、關係、責任與一致性限制。

---

## 1. 模型範圍與前提

- 系統服務單一公司及單一倉庫，不建立租戶、公司或多倉調撥模型。
- 每種可獨立交易及管理庫存的規格建立一個公司料號。
- 本次專題只處理 TWD，不建立多幣別換算。
- 不建立批號、序號、隔離或損壞庫存；只有驗收合格數量計入可出貨實體庫存。
- 一張 SO 可分批產生多張 DO；一張 DO 只屬於一張 SO。
- 一張已過帳 DO 只產生一筆應收。
- 一張 PO 可包含多張 SO 的需求及一般補庫，但每筆 PO 明細最多只對應一筆 SO 明細。
- 採購資料模型止於 PO、到貨驗收與入庫；不建立供應商發票、應付帳款、付款或應付核銷實體。
- 儀表板主要由交易資料查詢計算，不先建立永久統計資料表。
- 正式保存的 PDF 只包含 PO 與 DO；每張單據只保存一份正式檔案及作廢資訊。

詳細採用理由請參閱 [09-decision-log.md](09-decision-log.md)。

## 2. 資料設計原則

### 2.1 表頭與明細

SO、PO、收貨、DO、取消申請及收款核銷等具有多品項或多分配資料的交易，使用表頭與明細分開保存。表頭負責交易對象、狀態及共同條件，明細負責品項、數量、價格與來源關係。

### 2.2 交易條件快照

SO 送審時保存實際採用的公司料號、客戶料號、成交單價、稅率、付款條件、交易單位、換算倍率及交貨資料。主檔後續異動不得直接改寫既有交易。

PO 明細保存本次採購單價、單位及換算倍率。系統可帶入同一供應商與公司料號最近一次已核准 PO 單價，但該數值只是輸入預設，不是供應商價格主檔。

### 2.3 目前狀態與不可修改歷程

庫存及預留均採「目前狀態＋事件歷程」：目前狀態供查詢與鎖定，事件歷程只新增、不修改、不刪除，並可重新驗算目前值。

已完成交易若需更正，使用取消、作廢或反向紀錄，不直接覆蓋原始結果。

### 2.4 數量與金額

- SO、PO、收貨、DO 與庫存相關資料同時保存使用者輸入數量、交易單位、換算倍率及基準數量。
- 庫存餘額、異動、預留與預留事件全部使用公司料號的庫存基準單位。
- 未稅單價保存至小數 2 位；數量、基準數量與換算倍率保存至小數 3 位，實際可輸入位數再受單位的小數位規則限制。
- 售價及 PO 採購單價保存未稅 TWD；應收依實際出貨量、SO 單價快照及 5% 稅率計算。PO 單價不代表已付款或會計成本。
- SO 明細須明確保存計價單位、計價所使用的數量、未稅單價及送審時計算的未稅小計；表頭總額由明細依固定四捨五入規則計算並保存，使核准、DO、應收及分析採用相同金額基準。

### 2.5 資料停用與刪除

已被交易引用的主檔不做實體刪除，改以啟用狀態控制後續使用。已送審、核准、過帳、收款或作廢的交易及其歷程不得實體刪除。

## 3. 核心實體總覽

| 範圍 | 主要實體 | 主要責任 |
| --- | --- | --- |
| 帳號與權限 | `app_user`、`role`、`permission`、角色與權限關聯 | 登入身分、多角色、個別額外授權與最終權限計算 |
| 主檔 | `customer`、`supplier`、`company_item`、`inventory_policy`、單位換算、客戶料號對應與客戶價格 | 提供交易可重複使用且經核准的資料與預設政策 |
| 銷售 | `sales_order`、`sales_order_line`、餘量取消申請與明細 | 保存正式需求、交易快照、核准狀態與有效數量 |
| 採購 | `purchase_order`、`purchase_order_line` | 保存關聯 SO 及一般補庫需求、PO 採購單價、核准與供應進度 |
| 驗收入庫 | `goods_receipt`、`goods_receipt_line` | 保存分批到貨、合格、損壞與規格不符數量 |
| 庫存與預留 | `inventory_balance`、`inventory_transaction`、`inventory_reservation`、`inventory_reservation_event`、庫存調整表頭與明細 | 保存實體數量、異動、承諾、例外調整及其來源 |
| 出貨 | `delivery_order`、`delivery_order_line` | 保存分批履約、實際出貨及過帳結果 |
| 應收與收款 | `receivable`、`payment`、`payment_allocation` | 保存應收、實際入帳與多筆核銷關係 |
| 核准與稽核 | `approval_request`、`approval_action`、`audit_log` | 保存每輪送審、決定與重要操作紀錄 |
| 文件 | `document_file` | 保存 PO／DO 單一正式 PDF 的位置及作廢資訊 |
| LINE 與 AI | LINE 綁定與驗證、單輪 AI 請求、Webhook 防重、`ai_operational_summary` 及營運助理的對話 | 保存本人綁定、單輪解析確認、SO 草稿來源、摘要紀錄及營運助理每一輪的問答 |

## 4. 主檔與銷售資料模型

```mermaid
erDiagram
    APP_USER ||--o{ SALES_ORDER : responsible_for
    CUSTOMER ||--o{ CUSTOMER_ITEM_MAPPING : owns
    COMPANY_ITEM ||--o{ CUSTOMER_ITEM_MAPPING : maps_to
    CUSTOMER_ITEM_MAPPING ||--o{ CUSTOMER_PRICE : has_versions
    SUPPLIER o|--o{ COMPANY_ITEM : preferred_by
    COMPANY_ITEM ||--|| INVENTORY_POLICY : governed_by
    COMPANY_ITEM ||--o{ ITEM_UNIT_CONVERSION : supports
    UNIT_OF_MEASURE ||--o{ ITEM_UNIT_CONVERSION : defines

    CUSTOMER ||--o{ SALES_ORDER : places
    SALES_ORDER ||--|{ SALES_ORDER_LINE : contains
    CUSTOMER_ITEM_MAPPING ||--o{ SALES_ORDER_LINE : selected_by
    COMPANY_ITEM ||--o{ SALES_ORDER_LINE : snapshot_item

    SALES_ORDER ||--o{ SALES_ORDER_CANCELLATION : has
    SALES_ORDER_CANCELLATION ||--|{ SALES_ORDER_CANCELLATION_LINE : contains
    SALES_ORDER_LINE ||--o{ SALES_ORDER_CANCELLATION_LINE : reduces
```

### 4.1 主檔實體

| 實體 | 主要資料 | 關係與限制 |
| --- | --- | --- |
| `customer` | 客戶編號、名稱、統編、聯絡人、電話、Email、地址、付款條件、狀態、建立者、版本 | 客戶編號由系統依 ID 產生（`CUS-` 加 6 位數），建立時先寫入再回填，因此欄位可為空；統編可空，有填寫時唯一；啟用後名稱與統編鎖定，聯絡資料可直接修改並寫入稽核；新客戶預設 `DUE_0`；付款條件只由財務主管直接修改；核准後的啟用、停用與重新啟用由業務主管處理，異動前後值、原因、操作者與時間寫入稽核紀錄 |
| `supplier` | 供應商編號、名稱、統編、聯絡人、電話、Email、地址、狀態、建立者、版本 | 供應商編號由系統依 ID 產生（`SUP-` 加 6 位數），建立時先寫入再回填，因此欄位可為空；統編可空，有填寫時唯一；啟用後名稱與統編鎖定，聯絡資料可直接修改並寫入稽核；核准啟用後才可建立正式 PO；核准後的啟用、停用與重新啟用由採購主管處理 |
| `company_item` | 公司料號、品名、庫存基準單位、偏好供應商、狀態、建立者、版本 | 每種獨立庫存規格一筆；品名為自由輸入文字，包含材質與規格；公司料號由使用者輸入，去除空白並轉大寫後唯一；啟用後公司料號、品名及庫存基準單位鎖定，偏好供應商與單位換算可直接修改並寫入稽核；偏好供應商可為空且只作為 PO 預設值；核准後的啟用、停用與重新啟用由業務主管處理 |
| `inventory_policy` | 公司料號、安全庫存基準數量、版本 | 與公司料號一對一，料號建立時同步建立，安全庫存預設為 0；停用料號仍保留；只由採購主管或具相應細部權限者修改，異動前後值寫入稽核紀錄 |
| 單位（程式內列舉 `UnitOfMeasure`） | 單位代碼、名稱、小數位規則 | 不建立資料表；供商品換算及交易單位使用，其他資料表直接保存單位代碼；新增單位須修改列舉並重新部署 |
| `item_unit_conversion` | 公司料號、交易單位、換算倍率 | 不區分銷售或採購用途，設定的單位 SO 與 PO 皆可使用；同一料號與單位組合唯一；倍率須大於零；庫存基準單位倍率固定為 1，不另存換算列；料號啟用後可由具料號修改權限者新增或修改其他單位倍率，不另送審但寫入稽核，既有交易保留當下倍率快照 |
| `customer_item_mapping` | 客戶、客戶料號、公司料號、狀態、建立者、版本 | 客戶料號選填，未填時以公司料號代入；建立、修改、送審、核准與重新啟用時，客戶與公司料號皆須為啟用；同一客戶與客戶料號不分狀態唯一，停用後只能重新啟用原對應；啟用後客戶、客戶料號與公司料號不得修改；一個公司料號可被多個客戶料號使用；核准後的啟用、停用與重新啟用由業務主管處理 |
| `customer_price` | 客戶料號對應、計價單位、未稅單價、狀態、建立者、覆核者與覆核時間、撤銷者、撤銷時間與原因、版本 | 狀態為 `PENDING_REVIEW / ACTIVE / REJECTED / REPLACED / REVOKED`；計價單位須為料號的庫存基準單位或已設定換算的單位；同一客戶料號與計價單位最多一筆 `ACTIVE`，也最多一筆 `PENDING_REVIEW`，建立與覆核時鎖定客戶料號對應列以依序處理；新版本核准時立即取代舊版本 |

### 4.2 SO 與取消實體

| 實體 | 主要資料 | 關係與限制 |
| --- | --- | --- |
| `sales_order` | SO 編號、客戶、客戶訂單編號、負責業務、建立者、建立管道、狀態、付款條件快照、要求交期、交貨方式與地址、收貨聯絡人與電話、備註、未稅總額、稅額、含稅總額、送審與核准時間、明細異動時間、版本 | SO 編號依 ID 產生（`SO-` 加 6 位數，D-050）；狀態為 `DRAFT / PENDING_APPROVAL / RETURNED / APPROVED / CLOSED / CANCELLED`；建立管道為 `WEB / LINE_AI`；交貨方式為 `DELIVERY / CUSTOMER_PICKUP`，外送時送審須有地址與收貨聯絡資訊；付款條件與金額為送審快照，草稿為空；明細整批取代時更新明細異動時間，使表頭版本一併遞增；核准前不得預留、建立關聯 PO 或產生 DO；送審與核准歷程由核准實體保存 |
| `sales_order_line` | SO、行號、客戶料號對應、輸入數量與單位；送審快照：公司料號、客戶料號、換算倍率、基準數量、引用的價格、計價數量與單位、未稅單價、未稅小計與稅率 | 同一 SO 內行號唯一；同一「客戶料號對應＋訂購單位」只能出現一次；快照欄位於送審時寫入，草稿為空；計價單位等於訂購單位（D-050）；核准後不可直接更換公司料號；已出貨與已取消數量由已過帳 DO 及已核准取消明細計算 |
| `sales_order_cancellation` | 取消申請編號、SO、原因、狀態、建立者、核准時間、明細異動時間、版本 | 編號依 ID 產生（`SOC-` 加 6 位數）；狀態為 `DRAFT / PENDING_APPROVAL / RETURNED / APPROVED / WITHDRAWN`；同一 SO 同時最多一張 `DRAFT / PENDING_APPROVAL / RETURNED` 的申請（D-054）；只有 `APPROVED` 的申請計入已取消量 |
| `sales_order_cancellation_line` | 取消申請、SO 明細、取消數量與單位、取消基準數量 | 同一申請內每筆 SO 明細只能出現一次；單位沿用 SO 明細的訂購單位，基準數量依送審時的換算倍率計算；不得超過可取消量 |

負責業務與建立者分開保存，負責業務須為啟用中且有效權限包含 `SO_CREATE` 的使用者，未指定時為建立者。LINE AI 建立草稿時，仍須有明確的負責業務。

## 5. 採購、入庫、庫存與出貨資料模型

```mermaid
erDiagram
    SUPPLIER ||--o{ PURCHASE_ORDER : receives
    PURCHASE_ORDER ||--|{ PURCHASE_ORDER_LINE : contains
    COMPANY_ITEM ||--o{ PURCHASE_ORDER_LINE : purchases
    SALES_ORDER_LINE o|--o{ PURCHASE_ORDER_LINE : source_for

    PURCHASE_ORDER ||--o{ GOODS_RECEIPT : received_by
    GOODS_RECEIPT ||--|{ GOODS_RECEIPT_LINE : contains
    PURCHASE_ORDER_LINE ||--o{ GOODS_RECEIPT_LINE : fulfills

    COMPANY_ITEM ||--|| INVENTORY_BALANCE : has
    COMPANY_ITEM ||--o{ INVENTORY_TRANSACTION : changes
    SALES_ORDER_LINE ||--o| INVENTORY_RESERVATION : owns
    INVENTORY_RESERVATION ||--o{ INVENTORY_RESERVATION_EVENT : records
    INVENTORY_ADJUSTMENT ||--|{ INVENTORY_ADJUSTMENT_LINE : contains
    INVENTORY_ADJUSTMENT o|--o| INVENTORY_ADJUSTMENT : reverses
    INVENTORY_ADJUSTMENT ||--o{ INVENTORY_TRANSACTION : produces

    SALES_ORDER ||--o{ DELIVERY_ORDER : fulfilled_by
    DELIVERY_ORDER ||--|{ DELIVERY_ORDER_LINE : contains
    SALES_ORDER_LINE ||--o{ DELIVERY_ORDER_LINE : fulfills
```

### 5.1 PO 與收貨實體

| 實體 | 主要資料 | 關係與限制 |
| --- | --- | --- |
| `purchase_order` | PO 編號（`PO-000001`）、供應商 ID、狀態、預計到貨日、備註、未稅總額、建立者、送審與核准時間、取消原因／操作者／時間、短收結案原因／操作者／時間、明細更新時間、版本 | 狀態為 `DRAFT / PENDING_APPROVAL / RETURNED / APPROVED / PARTIALLY_RECEIVED / CLOSED / CANCELLED`；一張 PO 只能有一個供應商及 TWD 幣別；核准後才列入採購在途；只保存未稅金額，稅額只在 PDF 上算出（D-064）；全部收齊而結案的 PO 沒有短收結案資料（D-069） |
| `purchase_order_line` | PO、行號、公司料號 ID、來源 SO 明細 ID（可空）、訂購數量與單位、換算倍率、基準數量、未稅採購單價、未稅小計、累計合格入庫基準數量、不再等的基準數量、明細狀態 | 來源 SO 明細有值就是關聯 SO，沒有值就是一般補庫，不另存用途欄位（D-062）；每筆明細最多對應一筆 SO 明細；同一 PO 的行號唯一；狀態為 `OPEN / COMPLETED / CLOSED_SHORT / CANCELLED`；累計合格入庫量在每次收貨時累加（D-068） |
| `goods_receipt` | 收貨編號（`GR-000001`）、PO、實際到貨日、過帳者、過帳時間 | 建立即過帳，沒有草稿與狀態欄位；一張 PO 可分批建立多張收貨紀錄；過帳前須顯示完整確認內容；過帳後不得修改，本次專題不建立收貨沖銷模型 |
| `goods_receipt_line` | 收貨、PO 明細、實收、合格、損壞、規格不符數量（PO 明細的單位）、合格基準數量、異常原因 | 合格、損壞與規格不符數量合計等於本次實收；有損壞或規格不符時原因必填；實收不得超過 PO 明細的未結量；只有合格數量產生實體入庫異動 |

同一公司料號若供應不同 SO 明細，必須建立不同 PO 明細。已知超出來源 SO 尚待規劃供應量的數量，另建一般補庫明細。

### 5.2 庫存與預留實體

| 實體 | 主要資料 | 關係與限制 |
| --- | --- | --- |
| `inventory_balance` | 公司料號、可出貨實體數量 `on_hand_qty`、版本、更新時間 | 每個公司料號建立時即建立一筆；停用後仍保留；只由庫存服務更新 |
| `inventory_transaction` | 公司料號、基準數量增減、異動類型、來源 ID、操作者、發生時間 | 只新增；類型至少包含期初、合格入庫、出貨、調整與反向更正；來源 ID 指向哪一張單據由異動類型決定，因此不建立外鍵；原因保存在來源單據 |
| `inventory_reservation` | SO 明細、SO、SO 編號快照、公司料號、目前有效預留 `open_qty`、版本 | 每筆 SO 明細最多一筆，SO 核准時建立，預留量可為 0；只由庫存服務更新；SO 編號快照供庫存畫面與錯誤訊息使用 |
| `inventory_reservation_event` | 預留、事件類型、基準數量、來源類型、來源 ID、操作者、發生時間 | 只新增；事件為 `RESERVE`、`CONSUME` 或 `RELEASE`，數量一律大於零；以來源類型＋來源 ID 指向來源（D-052） |
| `inventory_adjustment` | 調整編號、原因類型、說明、狀態、被更正的原調整、操作者、過帳時間、版本 | 調整編號依 ID 產生（`ADJ-` 加 6 位數）；不另走通用核准；狀態為 `POSTED / REVERSED`。原因類型為 `OPENING_BALANCE / COUNT_DIFFERENCE / DAMAGE / OTHER`；期初庫存只允許正數，且每個尚無庫存異動或預留的公司料號只能建立一次；每張調整最多被更正一次，更正紀錄本身不得再被更正 |
| `inventory_adjustment_line` | 調整、公司料號、基準數量增減 | 一次調整可包含多個商品，同一商品只能出現一次；數量不得為 0；每筆明細產生一筆實體庫存異動，不產生預留事件 |

預留事件的來源限制：

| 事件與來源類型 | 來源 ID 指向 | 結果 |
| --- | --- | --- |
| `RESERVE / SO_APPROVAL` | SO 核准申請 | SO 核准後依可用庫存增加預留 |
| `RESERVE / PO_RECEIPT` | 收貨明細 | 關聯 PO 合格入庫後補足來源 SO 預留，補足量不超過來源 SO 目前還缺的數量（D-063） |
| `CONSUME / DO_POSTING` | DO 明細 | 出貨過帳後使用相應預留，數量為實際出貨量 |
| `RELEASE / SO_CANCELLATION` | 餘量取消申請 | 餘量取消核准後，釋放超過剩餘需求的預留（D-054） |

庫存調增可直接執行；調減不得超過當下可用庫存。若調減後 `on_hand_qty` 將低於有效預留總量，系統拒絕操作並列出受影響 SO。庫存調整不產生預留事件，也不重新分配既有缺料 SO。

### 5.3 DO 實體

| 實體 | 主要資料 | 關係與限制 |
| --- | --- | --- |
| `delivery_order` | DO 編號（`DO-000001`）、SO ID、狀態、預計與實際出貨日、備註、建立者、完成揀貨者與時間、過帳者與時間、撤回或作廢的原因／操作者／時間、版本 | 狀態為 `DRAFT / READY / POSTED / VOIDED`；一張 DO 只屬於一張 SO，只存 ID；交貨地址與聯絡人從 SO 讀，不另存；只能成功過帳一次 |
| `delivery_order_line` | DO、行號、SO 明細 ID、公司料號 ID、單位、換算倍率、預計出貨數量與基準數量、實際出貨數量與基準數量 | 單位與換算倍率複製自 SO 明細（D-074）；同一張 DO 裡同一筆 SO 明細只能出現一次；同一 SO 明細所有 `DRAFT` 預計量加上 `READY` 實際量不得超過有效預留；實際量在完成揀貨時寫入，0 ≤ 實際量 ≤ 預計量（D-071）；過帳後依實際量產生出貨異動及預留使用事件 |

`READY` 表示揀貨與數量確認完成、三聯出貨單已產生，等待交付司機並過帳。DO 草稿不提供修改；業務可撤回自己的 `DRAFT`，倉管可作廢 `DRAFT` 或 `READY`；`READY` 作廢時對應 PDF 一併作廢，但不扣庫存或使用預留。需更正時建立新 DO，每張 DO 只保存一份正式 PDF。`POSTED` 不直接作廢。

## 6. 庫存一致性與併發控制

```text
on_hand_qty
＝該公司料號所有有效 inventory_transaction.quantity_change 加總

reservation.open_qty
＝RESERVE 事件加總－CONSUME 事件加總－RELEASE 事件加總

可用庫存
＝on_hand_qty－該公司料號所有 reservation.open_qty 加總
```

必須維持：

1. `on_hand_qty ≥ 0`。
2. `reservation.open_qty ≥ 0`。
3. `on_hand_qty ≥ 同一公司料號的有效預留總量`。
4. 餘額與實體異動加總一致。
5. 預留目前值與預留事件加總一致。

SO 核准、關聯 PO 合格入庫、DO 建立或修改、DO 過帳及庫存調整須在同一資料庫交易中：

1. 依公司料號固定順序鎖定 `inventory_balance`。
2. 重新查詢目前餘額及有效預留，不使用畫面載入時的舊數字。
3. 驗證操作後仍符合一致性規則。
4. 新增不可修改的異動或預留事件。
5. 更新對應的目前狀態。

交易隔離層級採 READ COMMITTED，鎖定後的查詢才會讀到其他交易已提交的最新預留（D-052）。

PO 收貨、取消已核准 PO 及短收結案，都先鎖定 PO 表頭，再依公司料號鎖定庫存餘額（D-068）。

DO 建立、修改及過帳時，還須鎖定相關預留與有效 DO 明細，重新加總同一 SO 明細所有 `DRAFT / READY` 數量，避免多張 DO 草稿各自通過檢查後合計超用預留。

一致性檢查應納入自動化測試，並可於展示前執行，列出餘額或預留不一致的公司料號與差異。

## 7. 應收與收款資料模型

```mermaid
erDiagram
    CUSTOMER ||--o{ RECEIVABLE : owes
    DELIVERY_ORDER ||--o| RECEIVABLE : generates_after_posting
    RECEIVABLE ||--|{ RECEIVABLE_LINE : contains
    CUSTOMER ||--o{ PAYMENT : makes
    PAYMENT ||--|{ PAYMENT_ALLOCATION : allocates
    RECEIVABLE ||--o{ PAYMENT_ALLOCATION : settled_by
```

| 實體 | 主要資料 | 關係與限制 |
| --- | --- | --- |
| `receivable` | 應收編號、DO、DO 編號快照、SO、SO 編號快照、客戶、狀態、未稅金額、稅額、含稅總額、付款條件、實際出貨日、到期日、外部發票號碼與日期、確認者與確認時間 | 每張已過帳 DO 恰有一筆；正式應收的外部發票號碼不得重複；財務主管只能更正外部發票號碼或日期，更正前後值與原因由稽核紀錄保存 |
| `receivable_line` | 應收、行號、DO 明細、SO 明細、公司料號、客戶料號、出貨量、單位、SO 未稅單價、小計 | 每筆實際出貨量大於 0 的 DO 明細一筆；建立當下的快照，之後不修改（D-076） |
| `payment` | 客戶、client request ID、收款日期、含稅收款金額、方式、外部參考號碼、狀態、建立及作廢資料 | 一筆代表一筆實際入帳；`client_request_id` 唯一，用於防止網路重試造成重複收款；確認後不直接修改 |
| `payment_allocation` | 收款、應收、核銷金額 | 同一收款只能核銷同一客戶的正式應收；金額大於零且不得超過未收餘額 |

本次專題不處理預收、溢收或未分配款，因此一筆 `CONFIRMED` 收款的有效核銷明細加總必須等於收款金額。收款作廢時保留表頭與核銷明細，未收餘額只加總 `CONFIRMED` 收款的有效核銷。

```text
未收餘額
＝應收含稅總額－有效 payment_allocation 加總
```

確認收款時須鎖定涉及的應收，重新驗證未收餘額，再於同一交易中寫入收款與核銷明細。收款作廢屬財務例外，由財務主管處理。

## 8. 核准、權限、文件與稽核

```mermaid
erDiagram
    APP_USER ||--o{ USER_ROLE : has
    ROLE ||--o{ USER_ROLE : assigned
    ROLE ||--o{ ROLE_PERMISSION : grants
    PERMISSION ||--o{ ROLE_PERMISSION : included
    APP_USER ||--o{ USER_PERMISSION_GRANT : granted
    PERMISSION ||--o{ USER_PERMISSION_GRANT : targets
    APP_USER ||--o{ PASSWORD_TOKEN : receives

    APP_USER ||--o{ APPROVAL_REQUEST : submits
    APPROVAL_REQUEST ||--o{ APPROVAL_ACTION : records
    APP_USER ||--o{ APPROVAL_ACTION : performs

    APP_USER ||--o{ DOCUMENT_FILE : generates
```

### 8.1 帳號與授權

| 實體 | 主要資料 | 關係與限制 |
| --- | --- | --- |
| `app_user` | 登入 Email、姓名、密碼雜湊、狀態（`PENDING / ACTIVE / DISABLED`）、最後活動時間、授權最後異動時間、版本號 | Email 去除前後空白並轉為小寫後須唯一；`PENDING` 帳號尚未設定密碼，密碼雜湊為空；只有 `ACTIVE` 可登入或執行交易；角色或個別授權異動時更新授權最後異動時間，並由樂觀鎖自然遞增版本號；登入時以 UPDATE 語句直接更新最後活動時間，不遞增版本號 |
| `password_token` | 使用者、用途（`INVITE / RESET`）、token 雜湊、到期時間、使用時間、建立時間 | 只保存 token 的 SHA-256 雜湊且雜湊唯一，不保存原文；有效 24 小時、只能使用一次；同一使用者同用途產生新 token 時，未使用的舊 token 標記為已使用而作廢 |
| `role` | 角色代碼、名稱 | 角色是一組由系統預先建立的固定權限集合，不提供角色啟用或停用功能；主管角色包含同部門職員角色的全部權限，包含關係由程式中的對照定義，不另建資料表 |
| `permission` | 權限代碼、資源、操作 | 作為後端及前端一致的細部授權單位 |
| `user_role` | 使用者、角色 | 使用者可有多個角色 |
| `role_permission` | 角色、權限 | 定義角色預設權限 |
| `user_permission_grant` | 使用者、權限、原因、有效期間 | 只提供角色以外的額外業務權限，不提供個別 `DENY`；三項帳號與授權管理權限不得寫入；同一使用者與權限最多一筆 |

任何人不得修改自己的角色或個別權限。授權異動須保存異動前後內容、操作者及時間。角色與個別授權共用 `app_user.version` 進行併發控制；更新授權時修改 `authorization_updated_at`，使 JPA `@Version` 在同一交易中自然遞增，不另以 SQL 直接修改版本號。

內部使用者以個人 Email 作為登入識別，資料庫仍以不可變的數字 ID 建立關聯，Email 不作為主鍵。Email 由具使用者管理權限者建立或修改。系統寄出設定密碼與重設密碼的一次性連結（D-056），使用者點擊連結設定密碼，間接確認了 Email 可收信；本次專題不包含自行註冊與自助忘記密碼。

### 8.2 核准歷程

| 實體 | 主要資料 | 關係與限制 |
| --- | --- | --- |
| `approval_request` | 目標類型（`target_type`）、目標 ID（`target_id`）、送審輪次、目標顯示名稱與建立者快照、申請者、狀態、送審時間、版本號 | 以目標類型加 ID 指向唯一目標，目標存在性與類型一致性由核准服務驗證；顯示名稱與建立者在送審時保存，避免待核准清單反覆跨模組查詢；同一目標同時最多一筆待處理申請；每次退回後重新送審建立新一輪，保留舊輪次；版本號用於防止同一申請被重複處理 |
| `approval_action` | 核准申請、操作者 ID、動作、意見、時間 | 保存送審、核准、退回等只新增、不修改的完整歷程；核准動作不重複寫入 `audit_log` |

核准申請的目標類型至少包含客戶、公司料號、客戶料號對應、客戶價格、供應商、SO、PO 及未出貨餘量取消。付款條件由財務主管直接設定，不屬於核准目標。核准者不得是目標資料的建立者，也不得是本輪申請者；此跨表規則由服務層驗證並以整合測試覆蓋。目標在待核准期間由各模組拒絕修改，核准者看到的內容即為送審內容，因此核准與退回不另帶目標版本；同一申請被兩人同時處理時，由 `approval_request` 的版本號擋下後到者。

### 8.3 正式文件與稽核

| 實體 | 主要資料 | 關係與限制 |
| --- | --- | --- |
| `document_file` | 文件類型、來源單據 ID、正式編號、檔案位置、檔案大小、SHA-256、狀態、建立者與時間、作廢者／時間／原因 | 類型為 PO 或 DO；以類型加來源 ID 指向單據，`(document_type, source_id)` 唯一，每張單據最多一份正式 PDF（D-065）；狀態為 `ACTIVE / VOIDED`，作廢只改狀態，檔案保留且仍可下載（D-061）；每次下載重算雜湊比對 |
| `audit_log` | 操作者 ID、操作類型、目標類型與目標 ID、異動摘要、修改前後內容、時間、必要原因 | 操作者以不可變 ID 快照保存，不建立對使用者實體的 JPA 關聯，系統排程以 `0` 代表；修改前後內容為長文字欄位；記錄設定類資料（帳號、主檔）的異動，不取代交易或核准原始資料；只新增、不修改或刪除，查詢由 IT 從資料庫進行（D-060） |

稽核紀錄的 `actor_id` 是操作發生當下的身分識別快照。寫入時直接使用已驗證 JWT 對應的使用者 ID，不為了建立稽核紀錄再次查詢使用者，也不讓稽核模組依賴帳號模組的實體。

目前寫入稽核的對象為使用者、客戶、公司料號（含安全庫存）、客戶料號對應及供應商。SO、核准、庫存異動與預留本身就是只新增、不修改的歷程，不重複寫入稽核。

PDF 檔案本身存放於檔案儲存空間，不直接存入一般關聯資料表。

`document_file`、`approval_request` 與 `audit_log` 都使用類型加 ID 的記法，不建立對各目標資料表的外鍵。正式文件只由後端在核准或出貨流程中建立，來源是否存在由產生文件的模組負責；核准申請的目標由核准服務驗證。

## 9. LINE AI、營運摘要與營運助理資料

> LINE AI 本次不交付（D-106），`line_account_binding`、`line_binding_code`、`line_inbound_event`、`line_ai_request` 四張表本次沒有建立。

| 實體 | 主要資料 | 關係與限制 |
| --- | --- | --- |
| `line_account_binding` | 系統使用者、LINE user ID、狀態、綁定與解除時間 | 一個有效 LINE 身分只能綁定一個系統帳號；綁定由本人透過一次性驗證完成 |
| `line_binding_code` | 系統使用者、驗證碼摘要、到期時間、使用時間、狀態 | 只保存以伺服器端祕密金鑰計算的 HMAC 摘要；驗證碼只能成功使用一次，逾期即失效 |
| `line_inbound_event` | LINE event ID、LINE user ID、事件類型、接收與處理時間、處理結果 | event ID 唯一，用於 webhook 防重及驗證嘗試計數；不保存使用者輸入的驗證碼 |
| `line_ai_request` | 發起使用者、LINE event、原始文字、AI 解析結果、後端比對結果、缺漏與警示、狀態、確認期限與時間、提示詞與 schema 版本、建立的 SO | 每則訊息是獨立請求；狀態為 `PARSED / CONFIRMED / EXPIRED / FAILED`；多品項可保存於結構化 JSON，未經原發起者確認不得建立 SO 草稿 |
| `ai_operational_summary` | 產生者、本期與前期、篩選條件、包含的區塊、狀態、輸入快照、可引用的來源清單、AI 輸出、失敗原因與訊息、實際模型、提示詞版本、輸入與輸出 token 數、要求與完成時間 | 每次按需產生均保存一筆，失敗也保存；狀態為 `GENERATING / COMPLETED / FAILED`，只從 `GENERATING` 變一次；來源清單（`source_references_json`）含類型、ID、代碼與名稱，不放進送給 AI 的輸入，AI 引用的代號由後端依它驗證並能回到交易明細，改版前的紀錄為空；只存 ID，不建外鍵；索引 `(requested_by, status)`（D-090、D-093、D-104） |
| `ai_assistant_conversation` | 建立者、標題（第一個問題的前 50 字）、建立時間、最後提問時間 | 一段對話；只有建立者看得到；最後提問時間供清單排序；索引 `(user_id, last_asked_at)`（D-097、D-099） |
| `ai_assistant_turn` | 對話、狀態、問題、AI 回答、引用的來源、工具呼叫與結果、失敗原因與訊息、實際模型、提示詞版本、輸入與輸出 token 數、提問與完成時間 | 每一輪一筆，失敗也保存；狀態為 `COMPLETED / FAILED`；工具呼叫與結果存成 JSON，失敗時也保留已經查過的部分；前幾輪的問答與引用過的來源從這裡讀回，當成追問時的前文與可引用的來源；只存 ID，不建外鍵；索引 `(conversation_id, id)`（D-097、D-098、D-102） |

AI 不直接修改主檔、核准、庫存、應收或權限資料。LINE AI 建立的 SO 草稿與 Web 建立的草稿使用相同交易實體及後續流程。資料缺漏或有歧義時，請使用者重新送出完整訊息；LINE AI 的多輪會話與草稿版本鏈不在本次專題交付範圍。營運助理追問時的前文，直接用 `ai_assistant_turn` 裡前幾輪的問答組成，不另外保存對話記憶（D-102）。

HMAC 伺服器金鑰不得保存在資料庫、Git 版本庫或日誌；由部署環境的祕密管理服務或環境變數注入。本機設定若使用檔案，該檔案不得提交版本控制。

## 10. 衍生值與保存值

| 資料 | 處理方式 |
| --- | --- |
| 可用庫存 | 由 `on_hand_qty－有效預留總量` 計算 |
| 已規劃未下單量 | 由關聯 SO 明細且狀態為草稿、待核准或退回的 PO 未取消數量計算 |
| PO 明細未結量 | 由 `base_qty－accepted_base_qty－cancelled_base_qty` 計算；累計合格入庫量 `accepted_base_qty` 保存在 PO 明細，每次收貨時累加（D-068） |
| 採購在途量 | 由狀態為 `APPROVED / PARTIALLY_RECEIVED` 的關聯 PO 明細未結量加總；取消時不再等的數量 ＝ 基準數量，短收結案時 ＝ 剩下的未結量 |
| 尚待規劃供應量 | 由 SO 尚未供應需求扣除已預留、已規劃未下單及採購在途計算，最低為 0 |
| SO 已出貨、已取消與未出貨數量 | 由已過帳 DO 與已核准取消明細動態計算，不在 SO 明細重複保存 |
| SO 明細進行中 DO 數量 | 由 `DRAFT` DO 的預計量與 `READY` DO 的實際量加總；可通知出貨量 ＝ 有效預留 － 這個數量；可取消量 ＝ 剩餘需求 － 這個數量（D-072） |
| 應收未收餘額 | 由應收含稅總額減有效核銷明細加總計算 |
| 逾期及即將到期 | 依到期日、今日與未收餘額動態判定 |
| 儀表板指標 | 由交易資料依 [06-analytics-and-dashboard.md](06-analytics-and-dashboard.md) 的計算基準查詢，不先永久保存統計結果 |

`inventory_balance.on_hand_qty` 與 `inventory_reservation.open_qty` 雖然可以從歷程重算，仍保存為受控的目前狀態，以支援鎖定、即時查詢及一致性驗證。

## 11. 重要唯一性與完整性限制

| 限制 | 目的 |
| --- | --- |
| 公司料號唯一 | 避免不同商品共用庫存識別 |
| 客戶＋客戶料號唯一（不分狀態） | 避免輸入客戶料號後得到多個公司料號；以資料庫唯一約束直接保證 |
| 客戶編號、供應商編號唯一；統編有填寫時唯一 | 避免重複建立同一交易對象 |
| 同一客戶料號與計價單位最多一筆 `ACTIVE` 價格 | 確保 SO 送審取得唯一的已覆核價格，新版啟用時舊版轉為 `REPLACED` |
| 同一客戶料號與計價單位最多一筆 `PENDING_REVIEW` 價格 | 覆核時只有一筆候選，避免同時核准兩筆價格產生多筆 `ACTIVE` |
| SO、SO 取消申請、PO、收貨、DO 與庫存調整的編號各自唯一 | 提供可追溯的業務識別 |
| 同一 SO 同時最多一張未完成的取消申請 | 避免多張申請各自通過檢查後合計超過可取消量；由後端服務檢查 |
| PO 關聯明細只能指向一筆 SO 明細 | 落實方案 C 的來源粒度 |
| 同一文件類型與來源 ID 最多一份正式文件 | 每張單據只有一份正式 PDF |
| 每筆 SO 明細最多一筆預留目前狀態 | 統一查詢與事件累積位置 |
| DO 明細必須指向同一張 DO 所屬 SO 的明細 | 防止跨訂單錯誤出貨 |
| 同一 SO 明細的有效 DO 草稿總量不得超過有效預留 | 防止多張 `DRAFT / READY` DO 合計超用同一筆預留 |
| 每張已過帳 DO 最多一筆應收 | 避免重複請款 |
| 正式應收的外部發票號碼唯一 | 避免重複登錄發票 |
| 每個公司料號最多一筆 `OPENING_BALANCE` 期初異動 | 防止重複建立期初庫存；存在其他異動、預留或交易時也不得新增 |
| 同一收款與應收組合最多一筆有效核銷明細 | 避免重複分配；輸入確認前可在畫面調整，確認後須作廢整筆收款再重登 |
| 同一使用者與權限最多一筆個別授權 | 個別授權只提供額外權限；調整原因或有效期間時直接取代原設定；API 收到重複權限時先回 `400 PERMISSION_GRANT_DUPLICATED` |
| `password_token.token_hash` 唯一 | 每個連結只能對應一筆 token |
| LINE user ID 只允許一個有效綁定 | 防止同一 LINE 身分冒用多個帳號 |
| `line_inbound_event.line_event_id` 唯一 | 防止 webhook 重送造成重複解析、確認或建單 |
| `payment.client_request_id` 唯一 | 防止收款請求因網路重試而重複入帳 |

跨資料表的數量、核准者不得為建立者或本輪送審者及收款全額分配等限制，由後端服務在資料庫交易中驗證，並以整合測試覆蓋。個別授權的期間格式由 API 輸入驗證處理，使用者與權限的唯一組合由資料庫限制保證。

## 12. 後續實體資料庫設計事項

邏輯模型確認後，再於實體設計階段決定：

- MySQL 8.4 欄位型別、長度、精度、字元集與索引。
- 狀態及類型採資料庫列舉、檢查限制或代碼表。
- `approval_request` 的 `target_type`、`target_id` 索引設計。
- JSON 結構化資料的 schema、版本及敏感資料遮蔽方式。
- PDF 使用 AWS S3 儲存時的 object key、metadata、雜湊與存取方式。
- 高併發操作的悲觀鎖定及重試策略（交易隔離層級已定為 READ COMMITTED，見 D-052）。
- 儀表板查詢 View、索引及未來彙總表需求。

實體設計不得改變本文件已確認的業務關係；若實作發現需要調整，應先更新需求或決策紀錄，再同步修改資料模型。
