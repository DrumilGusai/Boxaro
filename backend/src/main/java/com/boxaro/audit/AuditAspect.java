package com.boxaro.audit;

import com.boxaro.common.TenantContext;
import com.boxaro.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.UUID;

@Aspect
@Component
@RequiredArgsConstructor
public class AuditAspect {

    private final AuditService auditService;

    @AfterReturning(
            pointcut = "(@annotation(org.springframework.web.bind.annotation.PostMapping) " +
                    "|| @annotation(org.springframework.web.bind.annotation.PutMapping) " +
                    "|| @annotation(org.springframework.web.bind.annotation.PatchMapping) " +
                    "|| @annotation(org.springframework.web.bind.annotation.DeleteMapping)) " +
                    "&& within(com.boxaro..*)",
            returning = "result")
    public void afterMutatingEndpoint(JoinPoint jp, Object result) {
        UUID tenantId = TenantContext.getOptional().orElse(null);
        if (tenantId == null) {
            return;
        }

        String controllerName = jp.getTarget().getClass().getSimpleName();
        if ("AuthController".equals(controllerName) || "AuditController".equals(controllerName)) {
            return;
        }

        Object payload = result instanceof ResponseEntity<?> re ? re.getBody() : result;
        if (payload instanceof byte[]) {
            return;
        }

        UUID userId = resolveUserId();
        String methodName = jp.getSignature().getName();
        String action = controllerName.replace("Controller", "") + "." + methodName;
        String entityType = deriveEntityType(controllerName);
        UUID entityId = resolveEntityId(jp, payload, tenantId);
        String ipAddress = resolveClientIp();

        auditService.record(tenantId, userId, action, entityType, entityId, null, payload, ipAddress);
    }

    private UUID resolveUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal up) {
            return up.getId();
        }
        return null;
    }

    private UUID resolveEntityId(JoinPoint jp, Object payload, UUID fallback) {
        if (payload != null) {
            try {
                Method idMethod = payload.getClass().getMethod("id");
                Object val = idMethod.invoke(payload);
                if (val instanceof UUID u) {
                    return u;
                }
            } catch (Exception ignored) {
                // Fall back to path variable
            }
        }
        if (jp.getSignature() instanceof MethodSignature sig) {
            Annotation[][] paramAnns = sig.getMethod().getParameterAnnotations();
            Object[] args = jp.getArgs();
            for (int i = 0; i < args.length && i < paramAnns.length; i++) {
                if (args[i] instanceof UUID u) {
                    for (Annotation ann : paramAnns[i]) {
                        if (ann instanceof PathVariable) {
                            return u;
                        }
                    }
                }
            }
        }
        return fallback;
    }

    private String deriveEntityType(String controllerName) {
        String base = controllerName.replace("Controller", "");
        if ("Tenant".equals(base)) {
            return "TENANT_SETTINGS";
        }
        return base.replaceAll("([a-z])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
    }

    private String resolveClientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            String forwarded = req.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return req.getRemoteAddr();
        }
        return null;
    }
}
