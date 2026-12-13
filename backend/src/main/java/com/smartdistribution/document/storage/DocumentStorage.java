package com.smartdistribution.document.storage;

/**
 * 正式文件檔案的存放位置；由 app.document.storage 決定使用本機資料夾或 S3 的實作
 * 使用的地方只依賴這個介面，換實作時不用改呼叫端
 * storageKey 例如 purchase-orders/2026/PO-000001.pdf
 */
public interface DocumentStorage {

    /**
     * 寫入檔案；同一個 storageKey 已有檔案時直接覆蓋
     *
     * @param storageKey 檔案位置
     * @param content    檔案內容
     */
    void save(String storageKey, byte[] content);

    /**
     * 讀取檔案；讀不到時拋出例外
     *
     * @param storageKey 檔案位置
     * @return 檔案內容
     */
    byte[] read(String storageKey);
}
