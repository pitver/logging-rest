package ru.vershinin.aspect;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Аспект для логгирования вызовов методов контроллеров.
 * Логирует:
 * - Входные параметры метода
 * - Время выполнения метода
 * - Результат выполнения (или исключение)
 */
@Aspect
@Component
public class LoggingAspect {

    private static final Logger logger = LoggerFactory.getLogger(LoggingAspect.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Точка соединения для всех методов в пакете controller и его подпакетах
     */
    @Pointcut("within(ru.vershinin.controller..*)")
    public void controllerMethods() {}

    /**
     * Точка соединения для всех публичных методов классов с аннотацией @RestController
     */
    @Pointcut("@within(org.springframework.web.bind.annotation.RestController)")
    public void restControllerMethods() {}

    /**
     * Основной advice, который оборачивает выполнение метода
     */
    @Around("controllerMethods() || restControllerMethods()")
    public Object logControllerMethod(ProceedingJoinPoint joinPoint) throws Throwable {
        ServletRequestAttributes attributes = 
            (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        
        if (attributes == null) {
            // Если нет контекста запроса, просто выполняем метод без логгирования
            return joinPoint.proceed();
        }

        HttpServletRequest request = attributes.getRequest();
        String methodName = joinPoint.getSignature().toShortString();
        String className = joinPoint.getTarget().getClass().getSimpleName();
        
        // Логируем информацию о запросе
        logger.info(">>> Вызов метода: {}.{} | URI: {} | Method: {}", 
            className, methodName, request.getRequestURI(), request.getMethod());

        // Логируем параметры метода
        logMethodParameters(joinPoint);

        long startTime = System.nanoTime();
        try {
            Object result = joinPoint.proceed();
            long duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startTime);

            // Логируем успешное выполнение
            logger.info("<<< Успешно: {}.{} | Время выполнения: {} мс | Результат: {}", 
                className, methodName, duration, truncateResult(result));

            return result;
        } catch (Throwable ex) {
            long duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startTime);
            
            // Логируем исключение
            logger.error("!!! Ошибка: {}.{} | Время до ошибки: {} мс | Исключение: {}", 
                className, methodName, duration, ex.getMessage(), ex);
            
            throw ex;
        }
    }

    /**
     * Логгирование параметров метода
     */
    private void logMethodParameters(ProceedingJoinPoint joinPoint) {
        Object[] args = joinPoint.getArgs();
        String[] paramNames = Arrays.stream(joinPoint.getSignature().getDeclaringType().getDeclaredMethods())
            .filter(m -> m.getName().equals(joinPoint.getSignature().getName()))
            .findFirst()
            .map(m -> Arrays.stream(m.getParameters())
                .map(p -> p.getName())
                .toArray(String[]::new))
            .orElse(new String[0]);

        if (args.length > 0) {
            Map<String, Object> params = new HashMap<>();
            for (int i = 0; i < args.length; i++) {
                String paramName = i < paramNames.length ? paramNames[i] : "arg" + i;
                params.put(paramName, args[i]);
            }
            try {
                logger.debug("Параметры метода: {}", objectMapper.writeValueAsString(params));
            } catch (Exception e) {
                logger.warn("Не удалось сериализовать параметры метода: {}", e.getMessage());
            }
        }
    }

    /**
     * Обрезает результат для предотвращения логгирования больших объектов
     */
    private String truncateResult(Object result) {
        if (result == null) {
            return "null";
        }
        
        try {
            String json = objectMapper.writeValueAsString(result);
            if (json.length() > 500) {
                return json.substring(0, 500) + "... [обрезано]";
            }
            return json;
        } catch (Exception e) {
            return result.toString();
        }
    }
}
