package vn.union.media.internal;

import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import vn.union.config.UnionProperties;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

@Slf4j
public class S3Storage implements Storage {

    private final S3Client client;
    private final S3Presigner presigner;
    private final String bucket;

    public S3Storage(UnionProperties.R2 r2) {
        this.bucket = r2.getBucket();
        var creds = StaticCredentialsProvider.create(AwsBasicCredentials.create(r2.getAccessKey(), r2.getSecretKey()));
        var endpoint = URI.create(r2.getEndpoint());
        var pathStyle = S3Configuration.builder().pathStyleAccessEnabled(true).build();
        this.client = S3Client.builder().endpointOverride(endpoint).region(Region.US_EAST_1)
                .credentialsProvider(creds).serviceConfiguration(pathStyle).build();
        this.presigner = S3Presigner.builder().endpointOverride(endpoint).region(Region.US_EAST_1)
                .credentialsProvider(creds).serviceConfiguration(pathStyle).build();
    }

    @Override
    public Optional<Meta> head(String key) {
        try {
            var res = client.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
            return Optional.of(new Meta(res.contentLength(), res.contentType()));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
    }

    @Override
    public byte[] get(String key) {
        return client.getObjectAsBytes(GetObjectRequest.builder().bucket(bucket).key(key).build()).asByteArray();
    }

    @Override
    public void put(String key, byte[] data, String contentType) {
        client.putObject(PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType).build(),
                RequestBody.fromBytes(data));
    }

    @Override
    public void delete(String key) {
        client.deleteObject(b -> b.bucket(bucket).key(key));
    }

    @Override
    public void deletePrefix(String prefix) {
        var paginator = client.listObjectsV2Paginator(ListObjectsV2Request.builder().bucket(bucket).prefix(prefix).build());
        List<ObjectIdentifier> ids = new java.util.ArrayList<>();
        paginator.contents().forEach(o -> ids.add(ObjectIdentifier.builder().key(o.key()).build()));
        for (int i = 0; i < ids.size(); i += 1000) {
            client.deleteObjects(DeleteObjectsRequest.builder().bucket(bucket)
                    .delete(Delete.builder().objects(ids.subList(i, Math.min(i + 1000, ids.size()))).build()).build());
        }
    }

    @Override
    public String presignPut(String key, String contentType, long contentLength, Duration ttl) {
        var put = PutObjectRequest.builder().bucket(bucket).key(key)
                .contentType(contentType).contentLength(contentLength).build();
        return presigner.presignPutObject(PutObjectPresignRequest.builder()
                .signatureDuration(ttl).putObjectRequest(put).build()).url().toString();
    }

    @Override
    public String presignGet(String key, Duration ttl) {
        var get = GetObjectRequest.builder().bucket(bucket).key(key).build();
        return presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(ttl).getObjectRequest(get).build()).url().toString();
    }
}
