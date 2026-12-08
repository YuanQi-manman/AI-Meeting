package cn.aimeeting.common;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.ErrorResponse;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    @ExceptionHandler(ApiException.class)
    ResponseEntity<?> api(ApiException e) {
        return ResponseEntity.status(e.status()).contentType(MediaType.APPLICATION_JSON).body(Map.of("code", e.code(), "message", e.getMessage()));
    }
    // 浏览器离开 SSE 页面导致连接不可写，不能再向已关闭的流写 JSON 错误。
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    void disconnected(AsyncRequestNotUsableException ignored) {}
    @ExceptionHandler(BindException.class)
    ResponseEntity<?> validation(BindException e) {
        var errors = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage()).toList();
        return ResponseEntity.badRequest().body(Map.of("code", "VALIDATION_ERROR", "message", "请检查输入内容", "errors", errors));
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<?> invalid(Exception e) {
        return ResponseEntity.badRequest().body(Map.of("code", "INVALID_REQUEST", "message", "请求格式或参数不正确"));
    }
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<?> uploadTooLarge(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(413).body(Map.of("code", "UPLOAD_TOO_LARGE", "message", "上传文件超过 5 MB 限制"));
    }
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected(Exception e) {
        if (e instanceof ErrorResponse error) {
            return ResponseEntity.status(error.getStatusCode()).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("code", "HTTP_" + error.getStatusCode().value(), "message", "请求路径、方法或格式不受支持"));
        }
        log.error("Unhandled server error ({}) at {}", e.getClass().getSimpleName(),
                java.util.Arrays.stream(e.getStackTrace()).filter(f -> f.getClassName().startsWith("cn.aimeeting.")).limit(5).toList());
        return ResponseEntity.internalServerError().body(Map.of("code", "INTERNAL_ERROR", "message", "服务暂时不可用，请稍后重试"));
    }
}
