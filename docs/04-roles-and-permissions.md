# 角色與權限規格

> 文件版本：v1.0  
> 建立日期：2026-09-29  
> 最後更新：2026-12-01  
> 文件定位：定義系統角色、兼任原則、核准責任與資料查看邊界。

## 角色模型

角色是一組預設權限，使用者可以持有多個角色，也可被個別授予角色以外的權限。本次專題的個別權限只提供額外授權，不提供 `DENY`。約 10 人的示範情境中，業務可兼任採購，業務主管也可兼任採購主管；未來改由專人負責時，只需重新指派角色與權限。

部門主管包含同部門職員的全部權限（D-058）：SALES_MANAGER 包含 SALES、PURCHASING_MANAGER 包含 PURCHASING、WAREHOUSE_MANAGER 包含 WAREHOUSE。指派時只需指派主管角色；指派畫面勾選主管時，被包含的職員角色顯示為已勾選並鎖住，並註明「已包含於某主管」。MANAGER 與 APP_ADMIN 不包含其他角色。

| 角色 | Role | 主要權限與責任 |
| --- | --- | --- |
| 業務 | `SALES` | 建立客戶、公司料號、客戶料號與 SO；查看客戶付款條件、SO 及其庫存、供應與缺料；申請未出貨餘量取消；通知出貨；經本人 LINE 綁定與授權後使用 LINE AI |
| 業務主管 | `SALES_MANAGER` | 包含業務的全部權限；覆核公司料號、客戶料號與價格；核准客戶、SO 與未出貨餘量取消；啟用或停用客戶、公司料號及客戶料號對應；查看全部業務的接單營收與交易降溫分析，以及缺貨分析；產生 AI 營運摘要（只含自己看得到的分析區塊）；使用 AI 營運助理 |
| 採購 | `PURCHASING` | 建立供應商、關聯 PO 與一般補庫 PO；查看全部缺貨；核對供應商、數量、PO 採購單價與交期；PO 核准後產生正式 PDF 並下單 |
| 採購主管 | `PURCHASING_MANAGER` | 包含採購的全部權限；查看全部缺貨與補貨進度；維護商品安全庫存；核准供應商與 PO；啟用或停用供應商；直接取消尚未收貨的已核准 PO 或處理短收結案；不得核准自己建立或在本輪送審的資料；產生 AI 營運摘要（只含缺貨與採購）；使用 AI 營運助理 |
| 倉管 | `WAREHOUSE` | 查看履約所需庫存、預留、待入庫及備貨資訊；依 PO 驗收入庫；依 DO 揀貨、包裝、產生出貨單及執行交車過帳 |
| 倉管主管 | `WAREHOUSE_MANAGER` | 包含倉管的全部權限；查看庫存與缺貨風險；建立一次性期初庫存；直接過帳具原因且可追溯的庫存調整；處理盤點差異及其他倉儲例外；調減侵蝕預留時系統拒絕操作 |
| 財務 | `FINANCE` | 核對應收草稿、填入外部發票資料並確認正式應收；登錄收款；追蹤未收、即將到期及逾期餘額 |
| 財務主管 | `FINANCE_MANAGER` | 直接設定客戶的 `DUE_0 / NET_30 / NET_60` 付款條件並留下異動紀錄；更正正式應收的外部發票號碼或日期；處理財務調整與收款例外；產生 AI 營運摘要（只含應收與逾期）；使用 AI 營運助理 |
| 營運主管 | `MANAGER` | 查看營運總覽與全公司的所有分析、缺貨風險；產生 AI 營運摘要並查看所有人的摘要；使用 AI 營運助理；追查來源；替代核准所有核准類型（D-059） |
| 系統管理員 | `APP_ADMIN` | 使用初始化建立的專用帳號管理其他使用者的帳號、角色與個別權限；建立帳號後由系統寄出設定密碼連結，使用者忘記密碼時寄送重設連結（D-056）；查看、停用或解除 LINE 綁定；其固定角色及授權不得透過 API 指派或修改 |

APP_ADMIN 不因管理帳號而自動取得業務資料、交易或核准權限。

## 兼任與職務分離原則

- 同一使用者可持有多個角色，但核准者不得是目標資料的建立者，也不得是該輪申請的送審者。
- `APP_ADMIN` 是初始化建立的固定專用角色，帳號只能持有 `APP_ADMIN`，不得兼任業務角色或取得個別額外授權；第一版不提供 API 指派、移除或修改其授權。
- 一般使用者可持有多個業務角色及個別額外授權，但任何人都不得修改自己的角色及個別權限。
- `USER_MANAGE`、`USER_ROLE_MANAGE` 與 `USER_PERMISSION_MANAGE` 僅屬於固定的 `APP_ADMIN` 角色，不可透過個別授權委派給一般使用者。
- 啟用中的一般使用者至少須保留一個角色；若要暫停其全部系統存取，應停用帳號，而不是清空角色。
- 原核准人建立或代為送審資料時，案件交由其他具相應核准權限者處理；所有核准類型另可由 MANAGER 以替代核准權限處理，不需先確認所有主要核准者都不符合條件，但 MANAGER 仍不得核准自己建立或本輪送審的資料。主管包含職員權限後，主管自己建立的資料也依此規則處理。
- MANAGER 可替代核准客戶、供應商、公司料號、客戶料號對應、客戶價格、SO、PO 及未出貨餘量取消（D-059），不因此取得付款條件設定、庫存調整或收款修改權限。
- MANAGER 不因營運管理或替代核准職責取得帳號、角色及個別權限管理能力。
- 具 `USER_MANAGE` 的 APP_ADMIN 可查詢使用者清單與詳情；一般使用者的建立、修改、停用及授權異動仍分別依細部權限限制。
- 判斷「某人是否可擔任某種職務」一律依有效權限，不依角色。例如 SO 負責業務須為啟用中且有效權限包含 `SO_CREATE` 的使用者（D-058）。
- 啟用中的帳號超過 90 天沒有活動時自動停用，APP_ADMIN 除外（D-057）。
- 所有建立、覆核、核准、退回、過帳、庫存調整、收款及授權異動均保存操作者、時間、結果與必要意見。

## 核准與生效矩陣

| 項目 | 建立或發起 | 覆核或核准 | 生效條件 |
| --- | --- | --- | --- |
| 客戶基本資料 | SALES | SALES_MANAGER 或具相應權限的 MANAGER | 核准後啟用；新客戶預設 `DUE_0`；核准後的停用或重新啟用由 SALES_MANAGER 直接執行並留存原因 |
| 付款條件 | FINANCE_MANAGER 或具相應細部權限者直接設定 | 不另設核准 | 新客戶預設 `DUE_0`；修改須保存前後值、原因、操作者與時間，其他角色只能查看 |
| 公司料號、客戶料號及對應關係 | SALES | SALES_MANAGER 或具相應權限的 MANAGER | 待覆核、已啟用、退回；已啟用後可供 SO 查用；停用或重新啟用由 SALES_MANAGER 直接執行並留存原因 |
| 客戶價格 | SALES | SALES_MANAGER 或具相應權限的 MANAGER | 保存未稅 TWD 單價與計價單位；核准後立即啟用並取代舊版本；SO 草稿可暫缺價格，但送審須引用 `ACTIVE` 價格 |
| 銷售訂單 SO | SALES、SALES_MANAGER；可另行指定負責業務 | SALES_MANAGER 或具相應權限的 MANAGER | 送審時保存交易快照；核准前不預留、不可建立關聯 PO、不可通知出貨；`DRAFT / RETURNED` 可放棄為 `CANCELLED` |
| 供應商 | PURCHASING | PURCHASING_MANAGER 或具相應權限的 MANAGER | 核准後可成為正式採購來源；停用或重新啟用由 PURCHASING_MANAGER 直接執行並留存原因 |
| 採購單 PO | PURCHASING | PURCHASING_MANAGER 或具相應權限的 MANAGER | 核准後才產生正式 PO PDF、向供應商下單並列入採購在途；取消尚未收貨的已核准 PO 或短收結案由 PURCHASING_MANAGER 直接執行並留存原因（D-069） |
| PO 收貨 | WAREHOUSE | 不另設核准 | PO 已核准且有未結數量；建立即過帳，只有合格數量入庫；過帳後不得修改或沖銷（D-068） |
| 安全庫存政策 | PURCHASING_MANAGER 或具相應細部權限者直接設定 | 不另設核准 | 以庫存基準單位保存；修改須留下前後值、操作者與時間，其他相關角色只能查看 |
| 出貨單 DO | SALES 通知出貨、系統建立 | 不另設主管核准 | SO 已核准，且預計出貨量均已預留；DO 草稿不提供修改，SALES 可撤回自己通知的草稿；由 WAREHOUSE 回報不高於預計量的實際出貨量（可為 0），完成揀貨與 PDF 後轉為 `READY`，交車時過帳；WAREHOUSE 可作廢 `DRAFT`、`READY`（D-070、D-071） |
| 簡化應收 | 系統依已過帳 DO 建立 | FINANCE 確認 | 一張 DO 對一筆應收；外部發票資料填妥後轉為正式應收；FINANCE_MANAGER 可更正外部發票號碼或日期（D-079） |
| 未出貨餘量取消 | SALES | SALES_MANAGER 或具相應權限的 MANAGER | 同一張 SO 同時只能有一張未完成的申請；核准後先取消未預留部分，預留超過剩餘需求時才釋放（D-054）；全部明細都沒有餘量時 SO 結案 |
| 庫存例外 | WAREHOUSE_MANAGER 或具相應細部權限者 | 不另設核准 | 直接過帳具原因且可追溯的調整；調減不得超過可用庫存，侵蝕預留時拒絕；更正以相反方向的新調整處理 |
| 財務例外 | FINANCE | FINANCE_MANAGER | 不直接改寫已完成的原始交易；保留例外原因與處理紀錄 |
| 一般使用者的角色與個別權限 | APP_ADMIN | 不得由帳號本人處理 | 保存異動前後差異、操作者與時間；APP_ADMIN 授權不在 API 可異動範圍；個別授權以整組替換方式新增、修改或刪除，同一權限只能授予一次 |

## 採購與收貨權限

| 權限 | 預設角色 | 用途 |
| --- | --- | --- |
| `PO_VIEW` | PURCHASING、PURCHASING_MANAGER、MANAGER | 查看 PO 清單與詳情，包含採購單價 |
| `PO_CREATE`、`PO_UPDATE`、`PO_SUBMIT` | PURCHASING、PURCHASING_MANAGER | 建立、修改、放棄與送審 PO 草稿 |
| `PO_APPROVE` | PURCHASING_MANAGER、MANAGER（替代核准） | 核准或退回 PO |
| `PO_CLOSE` | PURCHASING_MANAGER | 取消尚未收貨的已核准 PO、短收結案 |
| `PO_DOCUMENT_VIEW` | PURCHASING、PURCHASING_MANAGER、MANAGER | 下載正式 PO PDF |
| `GOODS_RECEIPT_VIEW` | PURCHASING、PURCHASING_MANAGER、WAREHOUSE、WAREHOUSE_MANAGER、MANAGER | 查看待收貨清單與收貨紀錄；回應不含採購單價 |
| `GOODS_RECEIPT_POST` | WAREHOUSE、WAREHOUSE_MANAGER | 過帳收貨 |

WAREHOUSE 沒有 `PO_VIEW`，看不到 PO 採購單價；驗收所需的 PO 與未結數量由待收貨清單提供。

## 出貨權限

| 權限 | 預設角色 | 用途 |
| --- | --- | --- |
| `DO_VIEW` | SALES、SALES_MANAGER、WAREHOUSE、WAREHOUSE_MANAGER、MANAGER | 查看 DO 清單與詳情；回應不含價格 |
| `DO_CREATE` | SALES、SALES_MANAGER | 通知出貨；撤回自己通知的 `DRAFT` |
| `DO_READY`、`DO_POST`、`DO_VOID` | WAREHOUSE、WAREHOUSE_MANAGER | 完成揀貨、出貨過帳、作廢 `DRAFT` 或 `READY` |
| `DO_DOCUMENT_VIEW` | SALES、SALES_MANAGER、WAREHOUSE、WAREHOUSE_MANAGER、MANAGER | 下載出貨單 PDF |

## 應收與收款權限

部門主管包含同部門職員的全部權限：FINANCE_MANAGER 也具有下表列給 FINANCE 的權限（D-078）。

| 權限 | 預設角色 | 用途 |
| --- | --- | --- |
| `RECEIVABLE_VIEW` | FINANCE、MANAGER | 查看應收清單與詳情、客戶的未收應收 |
| `RECEIVABLE_CONFIRM` | FINANCE | 填入外部發票資料，確認正式應收 |
| `RECEIVABLE_INVOICE_CORRECT` | FINANCE_MANAGER | 更正正式應收的外部發票號碼或日期 |
| `PAYMENT_VIEW` | FINANCE、MANAGER | 查看收款清單與詳情 |
| `PAYMENT_CONFIRM` | FINANCE | 登錄收款並核銷 |
| `PAYMENT_VOID` | FINANCE_MANAGER | 作廢已確認的收款 |

FINANCE 另具有 `CUSTOMER_VIEW`，登錄收款時用來選客戶。MANAGER 只能查看應收與收款，不能確認、收款或作廢。

## 分析權限

儀表板依區塊開放（D-085）。程式只檢查權限，不檢查角色。

| 權限 | 預設角色 | 用途 |
| --- | --- | --- |
| `DASHBOARD_VIEW_ALL` | MANAGER | 營運總覽與所有分析，全公司 |
| `ANALYTICS_SALES_VIEW_ALL` | SALES_MANAGER | 接單營收與交易降溫，全部業務 |
| `ANALYTICS_SALES_VIEW` | SALES、SALES_MANAGER | 接單營收與交易降溫，只看自己負責的 SO |
| `ANALYTICS_SHORTAGE_VIEW` | SALES_MANAGER、PURCHASING、PURCHASING_MANAGER、WAREHOUSE、WAREHOUSE_MANAGER | 缺貨與採購、供應商表現 |
| `ANALYTICS_RECEIVABLE_VIEW` | FINANCE、FINANCE_MANAGER | 應收與逾期 |

同時具有 `ANALYTICS_SALES_VIEW` 與 `ANALYTICS_SALES_VIEW_ALL` 時以 `_ALL` 為準。營運總覽只開放給 `DASHBOARD_VIEW_ALL`。

## AI 營運摘要權限

摘要包含哪些區塊依產生者的分析權限決定，不由前端指定（D-091）。

| 權限 | 預設角色 | 用途 |
| --- | --- | --- |
| `AI_SUMMARY_GENERATE` | MANAGER、SALES_MANAGER、PURCHASING_MANAGER、FINANCE_MANAGER | 產生摘要；查看自己產生的摘要 |
| `AI_SUMMARY_VIEW_ALL` | MANAGER | 查看所有人產生的摘要 |

WAREHOUSE_MANAGER 看得到缺貨分析，但不開放產生摘要。沒有 `AI_SUMMARY_VIEW_ALL` 時，查看別人的摘要回 `404`，不透露那筆存在。

## AI 營運助理權限

AI 用提問者自己的權限查資料：工具不依角色過濾，提問者沒有權限的分析由既有服務擋下（D-099）。

| 權限 | 預設角色 | 用途 |
| --- | --- | --- |
| `AI_ASSISTANT_USE` | MANAGER、SALES_MANAGER、PURCHASING_MANAGER、FINANCE_MANAGER | 開始對話、追問、查看自己的對話 |

對話只有建立者看得到，營運主管也一樣；查看別人的對話回 `404`，不透露那段對話存在。

## 分析資料查看範圍

- MANAGER：營運總覽、全公司分析、所有人的 AI 摘要與來源資料。
- PURCHASING、PURCHASING_MANAGER：全部缺貨、已規劃未下單、採購在途、補貨進度及供應商表現；缺貨分析不顯示 PO 採購單價，單價只在 PO 本身依採購權限顯示。
- WAREHOUSE、WAREHOUSE_MANAGER：可出貨實體數量、預留、待入庫、備貨、缺貨及履約資訊；不因查看缺貨而取得非必要售價或 PO 採購單價。
- SALES_MANAGER：全部業務的接單營收、交易降溫與缺貨資料。目前系統只有一個業務部門，部門範圍即全部業務。
- SALES：自己負責 SO 的接單營收與交易降溫；沒指定負責業務時自動帶入自己，指定其他業務回 `403`。資料歸屬依「負責業務」欄位，而不是建立者；交易週期也只用自己負責的 SO 計算（D-088）。SO 清單與詳情屬於作業資料，具 `SO_VIEW` 即可查看全部（D-051）。
- FINANCE、FINANCE_MANAGER：應收、收款、到期、逾期與帳齡資料；其他營運資料依另外授權顯示。

分析下鑽及欄位顯示仍受上述資料範圍與最小必要原則限制。通用資料匯出及可自訂欄位遮蔽功能不在本次專題交付範圍；若後續擴充，應先更新權限規則與決策紀錄。

## 稽核紀錄的查詢

稽核紀錄只寫入，不提供查詢 API 與畫面；需要追查時由 IT 依目標類型、目標 ID 與時間從資料庫查詢（D-060）。稽核紀錄不得修改或刪除。

未來擴充查詢畫面時，由各資源的核准者查看對應資源的異動紀錄：

| 稽核對象 | 可查看者 | 判斷權限 |
| --- | --- | --- |
| 使用者 | APP_ADMIN | `USER_MANAGE` |
| 客戶、客戶料號對應 | SALES_MANAGER、MANAGER | `CUSTOMER_APPROVE`、`CUSTOMER_ITEM_MAPPING_APPROVE` |
| 公司料號（含安全庫存） | SALES_MANAGER、PURCHASING_MANAGER、MANAGER | `COMPANY_ITEM_APPROVE` 或 `INVENTORY_POLICY_MANAGE` |
| 供應商 | PURCHASING_MANAGER、MANAGER | `SUPPLIER_APPROVE` |

