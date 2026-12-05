package com.smartdistribution.demo.seed;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 計畫裡的代號對應到資料庫 ID：主檔建好後記下來，之後建單據時用
 */
@Component
@Profile("demo-seed")
public class DemoRefs {

    private final Map<String, Long> supplierIds = new HashMap<>();
    private final Map<String, Long> itemIds = new HashMap<>();
    private final Map<String, Long> customerIds = new HashMap<>();
    //key 是「客戶代號/客戶料號」
    private final Map<String, Long> mappingIds = new HashMap<>();

    void putSupplier(String key, Long id) {
        supplierIds.put(key, id);
    }

    void putItem(String code, Long id) {
        itemIds.put(code, id);
    }

    void putCustomer(String key, Long id) {
        customerIds.put(key, id);
    }

    void putMapping(String customer, String customerItemCode, Long id) {
        mappingIds.put(customer + "/" + customerItemCode, id);
    }

    Long supplier(String key) {
        return require(supplierIds, key);
    }

    Long item(String code) {
        return require(itemIds, code);
    }

    Long customer(String key) {
        return require(customerIds, key);
    }

    Long mapping(String customer, String customerItemCode) {
        return require(mappingIds, customer + "/" + customerItemCode);
    }

    private static Long require(Map<String, Long> ids, String key) {
        Long id = ids.get(key);
        if (id == null) {
            throw new IllegalStateException("計畫裡沒有這個代號：" + key);
        }
        return id;
    }
}
