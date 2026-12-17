package com.vaultflow.sync.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaultflow.sync.SyncProperties;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Configuration;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** S3 兼容存储适配器（MinIO / OSS / COS / AWS S3 均可）。 */
@Component
public class S3SyncAdapter extends AbstractManifestSyncAdapter {

    private final SyncProperties properties;
    private volatile S3Client client;

    public S3SyncAdapter(ObjectMapper objectMapper, SyncProperties properties) {
        super(objectMapper, properties);
        this.properties = properties;
    }

    @Override
    public String providerType() {
        return "S3";
    }

    @Override
    public boolean testConnection() {
        if (!properties.isConfigured()) return false;
        HeadBucketRequest request = HeadBucketRequest.builder().bucket(properties.getS3().getBucket()).build();
        client().headBucket(request);
        return true;
    }

    @Override
    protected String readText(String key) {
        GetObjectRequest request = GetObjectRequest.builder()
                .bucket(properties.getS3().getBucket())
                .key(key)
                .build();
        try (ResponseInputStream<?> stream = client().getObject(request)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (NoSuchKeyException e) {
            return null;
        } catch (IOException e) {
            throw new UncheckedIOException("S3 读取失败", e);
        }
    }

    @Override
    protected void writeText(String key, String text) {
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(properties.getS3().getBucket())
                .key(key)
                .contentType("application/json; charset=utf-8")
                .build();
        client().putObject(request, RequestBody.fromBytes(text.getBytes(StandardCharsets.UTF_8)));
    }

    @Override
    protected void deleteText(String key) {
        DeleteObjectRequest request = DeleteObjectRequest.builder()
                .bucket(properties.getS3().getBucket())
                .key(key)
                .build();
        client().deleteObject(request);
    }

    private S3Client client() {
        if (client == null) {
            synchronized (this) {
                if (client == null) {
                    SyncProperties.S3 config = properties.getS3();
                    S3ClientBuilder builder = S3Client.builder()
                            .region(Region.of(config.getRegion()))
                            .credentialsProvider(StaticCredentialsProvider.create(
                                    AwsBasicCredentials.create(config.getAccessKey(), config.getSecretKey())))
                            .serviceConfiguration(S3Configuration.builder()
                                    .pathStyleAccessEnabled(true)
                                    .build());
                    if (config.getEndpoint() != null && !config.getEndpoint().isBlank()) {
                        builder.endpointOverride(URI.create(config.getEndpoint()));
                    }
                    client = builder.build();
                }
            }
        }
        return client;
    }
}
