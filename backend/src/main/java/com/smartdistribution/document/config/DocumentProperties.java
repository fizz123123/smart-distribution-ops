package com.smartdistribution.document.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * PDF文件相關設定
 *
 * @param storage  存放方式：local 存本機資料夾，s3 存 S3；由各 DocumentStorage 實作的啟用條件讀取
 * @param localDir 開發環境存放 PDF 的資料夾；相對路徑以應用程式啟動的位置為準
 * @param s3       存到 S3 時使用的 bucket 與 region
 */
@Validated
@ConfigurationProperties(prefix = "app.document")
public record DocumentProperties(
        @NotBlank String storage,
        @NotBlank String localDir,
        S3 s3
) {

    /**
     * S3 設定；storage 為 s3 時才會用到
     *
     * @param bucket 存放正式文件的 bucket
     * @param region bucket 所在的 region，例如 ap-northeast-1
     */
    public record S3(String bucket, String region) {
    }
}
