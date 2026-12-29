package com.stockpilot.exception;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.ui.Model;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URI;

@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessRuleException.class)
    public String handleBusinessRuleException(BusinessRuleException ex,
                                              HttpServletRequest request,
                                              RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        return resolveSafeRedirect(request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public String handleDataIntegrityViolation(DataIntegrityViolationException ex,
                                               HttpServletRequest request,
                                               RedirectAttributes redirectAttributes) {
        log.warn("Veri bütünlüğü ihlali: {}", ex.getMessage());
        redirectAttributes.addFlashAttribute("errorMessage",
                "Bu kayıt zaten mevcut veya benzersiz alan kuralı ihlal edildi.");
        return resolveSafeRedirect(request);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public String handleOptimisticLockingFailure(OptimisticLockingFailureException ex,
                                                 HttpServletRequest request,
                                                 RedirectAttributes redirectAttributes) {
        log.warn("Eşzamanlı güncelleme çakışması: {}", ex.getMessage());
        redirectAttributes.addFlashAttribute("errorMessage",
                "Kayıt başka bir işlem tarafından güncellendi. Lütfen sayfayı yenileyip tekrar deneyin.");
        return resolveSafeRedirect(request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public String handleAccessDenied(AccessDeniedException ex, Model model) {
        model.addAttribute("errorTitle", "Yetkisiz İşlem (403)");
        model.addAttribute("errorMessage", "Bu işlemi gerçekleştirmek için yeterli yetkiniz bulunmamaktadır.");
        return "error";
    }

    @ExceptionHandler({
            BindException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class
    })
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public String handleBadRequest(Exception ex, Model model) {
        log.warn("Geçersiz istemci isteği (400): {}", ex.getMessage());
        model.addAttribute("errorTitle", "Geçersiz İstek (400)");
        model.addAttribute("errorMessage", "Gönderilen istek parametreleri geçersiz veya eksik.");
        return "error";
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public String handleGenericException(Exception ex, Model model) {
        log.error("Beklenmeyen sistem hatası", ex);
        model.addAttribute("errorTitle", "Beklenmeyen Hata");
        model.addAttribute("errorMessage", "İşlem sırasında beklenmeyen bir sistem hatası oluştu. Lütfen daha sonra tekrar deneyin.");
        return "error";
    }

    private String resolveSafeRedirect(HttpServletRequest request) {
        String referer = request.getHeader("Referer");
        if (referer != null && !referer.isBlank() && !referer.contains("\\")) {
            try {
                URI uri = URI.create(referer.trim());
                String path = uri.getPath();
                String query = uri.getRawQuery();
                String target = path + (query != null ? "?" + query : "");
                if (path != null && path.startsWith("/") && !path.startsWith("//")
                        && !target.contains("\\") && !target.contains("://")) {
                    return "redirect:" + target;
                }
            } catch (IllegalArgumentException ignored) {
                // Invalid URI falls back to safe dashboard
            }
        }
        return "redirect:/dashboard";
    }
}
