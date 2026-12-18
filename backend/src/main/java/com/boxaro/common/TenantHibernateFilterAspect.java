package com.boxaro.common;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.hibernate.Session;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Aspect
@Order(Ordered.LOWEST_PRECEDENCE)
@Component
public class TenantHibernateFilterAspect {

    @PersistenceContext
    private EntityManager entityManager;

    @Around("@annotation(org.springframework.transaction.annotation.Transactional) || " +
            "@within(org.springframework.transaction.annotation.Transactional)")
    public Object enableTenantFilter(ProceedingJoinPoint pjp) throws Throwable {
        TenantContext.getOptional().ifPresent(tenantId -> {
            Session session = entityManager.unwrap(Session.class);
            if (session.getSessionFactory().getDefinedFilterNames().contains("tenantFilter")) {
                session.enableFilter("tenantFilter").setParameter("tenantId", tenantId);
            }
        });
        return pjp.proceed();
    }
}
