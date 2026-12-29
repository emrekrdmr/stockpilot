package com.stockpilot.service;

import com.stockpilot.entity.Role;
import com.stockpilot.entity.User;
import com.stockpilot.entity.enums.RoleName;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.RoleRepository;
import com.stockpilot.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class UserService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public List<User> findAll() {
        return userRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<User> findActiveUsers() {
        return userRepository.findByActiveTrue();
    }

    @Transactional(readOnly = true)
    public User findById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException("Kullanıcı bulunamadı: " + id));
    }

    @Transactional(readOnly = true)
    public User findByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new BusinessRuleException("Kullanıcı bulunamadı: " + username));
    }

    @Transactional(readOnly = true)
    public List<Role> findAllRoles() {
        return roleRepository.findAll();
    }

    @Transactional
    public User createUser(String username, String rawPassword, String fullName, String email,
                           RoleName roleName, String actorUsername) {
        if (username == null || username.isBlank()) {
            throw new BusinessRuleException("Kullanıcı adı boş bırakılamaz.");
        }
        if (fullName == null || fullName.isBlank()) {
            throw new BusinessRuleException("Ad soyad boş bırakılamaz.");
        }
        if (email == null || email.isBlank() || !EMAIL_PATTERN.matcher(email.trim()).matches()) {
            throw new BusinessRuleException("Geçerli bir e-posta adresi giriniz.");
        }
        if (rawPassword == null || rawPassword.length() < 6) {
            throw new BusinessRuleException("Şifre en az 6 karakter olmalıdır.");
        }
        if (roleName == null) {
            throw new BusinessRuleException("Rol seçilmelidir.");
        }

        String trimmedUsername = username.trim();
        String trimmedFullName = fullName.trim();
        String trimmedEmail = email.trim();

        if (userRepository.existsByUsername(trimmedUsername)) {
            throw new BusinessRuleException("Bu kullanıcı adı zaten kullanılıyor: " + trimmedUsername);
        }
        if (userRepository.existsByEmail(trimmedEmail)) {
            throw new BusinessRuleException("Bu e-posta adresi zaten kullanılıyor: " + trimmedEmail);
        }
        Role role = roleRepository.findByName(roleName)
                .orElseThrow(() -> new BusinessRuleException("Rol bulunamadı: " + roleName));

        User user = new User();
        user.setUsername(trimmedUsername);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setFullName(trimmedFullName);
        user.setEmail(trimmedEmail);
        user.setRole(role);
        user.setActive(true);

        User saved = userRepository.save(user);
        auditLogService.log(actorUsername, "CREATE_USER", "User", saved.getId(),
                "Kullanıcı oluşturuldu: " + saved.getUsername() + " (" + roleName + ")");
        return saved;
    }

    @Transactional
    public User changeUserRole(Long userId, RoleName newRoleName, String actorUsername) {
        User user = findById(userId);
        if (user.getRole().getName() == RoleName.ADMIN && newRoleName != RoleName.ADMIN && user.isActive()) {
            long activeAdmins = userRepository.countByRoleNameAndActiveTrue(RoleName.ADMIN);
            if (activeAdmins <= 1) {
                throw new BusinessRuleException("Sistemdeki son aktif ADMIN kullanıcısının rolü değiştirilemez.");
            }
        }
        Role newRole = roleRepository.findByName(newRoleName)
                .orElseThrow(() -> new BusinessRuleException("Rol bulunamadı: " + newRoleName));

        user.setRole(newRole);
        User saved = userRepository.save(user);
        auditLogService.log(actorUsername, "CHANGE_ROLE", "User", saved.getId(),
                "Kullanıcı rolü güncellendi: " + saved.getUsername() + " -> " + newRoleName);
        return saved;
    }

    @Transactional
    public User toggleActive(Long userId, boolean active, String actorUsername) {
        User user = findById(userId);
        if (!active && user.isActive() && user.getRole().getName() == RoleName.ADMIN) {
            long activeAdmins = userRepository.countByRoleNameAndActiveTrue(RoleName.ADMIN);
            if (activeAdmins <= 1) {
                throw new BusinessRuleException("Sistemdeki son aktif ADMIN kullanıcısı pasife alınamaz.");
            }
        }
        user.setActive(active);
        User saved = userRepository.save(user);
        auditLogService.log(actorUsername, active ? "ACTIVATE_USER" : "DEACTIVATE_USER", "User", saved.getId(),
                "Kullanıcı durumu güncellendi: " + saved.getUsername() + " -> " + (active ? "AKTİF" : "PASİF"));
        return saved;
    }
}
