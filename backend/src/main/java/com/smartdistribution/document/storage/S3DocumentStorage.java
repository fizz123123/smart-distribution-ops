package com.smartdistribution.document.storage;

import com.smartdistribution.document.config.DocumentProperties;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * 把正式文件存在 S3，部署環境使用
 * <p>
 * 下載一樣由後端讀檔、比對雜湊後再回傳，不讓前端直接連 S3，所以 bucket 不用開放公開讀取。
 * 讀寫失敗時直接拋出 SDK 的例外，由全域例外處理回 500 並帶 traceId。
 */
@Component
@ConditionalOnProperty(prefix = "app.document", name = "storage", havingValue = "s3")
public class S3DocumentStorage implements DocumentStorage, DisposableBean {

    private static final String PDF_CONTENT_TYPE = "application/pdf";

    private final S3Client s3Client;
    private final String bucket;

    public S3DocumentStorage(DocumentProperties documentProperties) {
        DocumentProperties.S3 s3 = documentProperties.s3();

        //設成 s3 卻沒給 bucket 或 region 時，啟動就失敗，不等到第一次產生 PDF 才發現
        if (s3 == null || !StringUtils.hasText(s3.bucket()) || !StringUtils.hasText(s3.region())) {
            throw new IllegalStateException(
                    "app.document.storage=s3 時必須設定 app.document.s3.bucket 與 app.document.s3.region"
            );
        }

        this.bucket = s3.bucket();
        //憑證走 SDK 的預設憑證鏈：EB 上是 instance profile，本機是 aws configure 的設定
        this.s3Client = S3Client.builder()
                .region(Region.of(s3.region()))
                .build();
    }

    @Override
    public void save(String storageKey, byte[] content) {
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(bucket)
                .key(storageKey)
                .contentType(PDF_CONTENT_TYPE)
                .build();

        s3Client.putObject(request, RequestBody.fromBytes(content));
    }

    @Override
    public byte[] read(String storageKey) {
        GetObjectRequest request = GetObjectRequest.builder()
                .bucket(bucket)
                .key(storageKey)
                .build();

        return s3Client.getObjectAsBytes(request).asByteArray();
    }

    /**
     * 應用程式關閉時釋放 S3Client 的連線
     */
    @Override
    public void destroy() {
        s3Client.close();
    }
}
