package com.ifrik.identity.internal;

import com.ifrik.identity.NewUser;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.Emails;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Phones;
import com.ifrik.shared.Role;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Inscription des clients et connexion par e-mail ou téléphone (ADR 0002, AC-5). */
@Service
class AuthService {

    private final UserDirectoryService directory;
    private final AppUserRepository users;
    private final RefreshTokenService refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final LoginThrottle throttle;
    private final String dummyHash;

    AuthService(UserDirectoryService directory, AppUserRepository users, RefreshTokenService refreshTokens,
            PasswordEncoder passwordEncoder, LoginThrottle throttle) {
        this.directory = directory;
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.throttle = throttle;
        // Comparé quand le compte n'existe pas, pour que la durée de réponse ne trahisse pas son existence.
        this.dummyHash = passwordEncoder.encode("ifrik-compte-inexistant");
    }

    @Transactional
    public IssuedTokens register(RegisterRequest request) {
        String displayName = (request.firstNames().strip() + " " + request.lastName().strip()).strip();
        if (displayName.length() > 120) {
            displayName = displayName.substring(0, 120);
        }
        AppUser user = directory.create(new NewUser(request.email(), request.phone(), displayName,
                request.password(), Role.CLIENT, null));
        return refreshTokens.issueNewFamily(user);
    }

    @Transactional
    public IssuedTokens login(LoginRequest request, String ip) {
        String login = request.login().strip();
        String accountKey = login.contains("@") ? Emails.normalize(login) : Phones.normalize(login);
        throttle.checkAllowed(ip, accountKey);
        Optional<AppUser> user = login.contains("@") ? users.findByEmail(accountKey) : users.findByPhone(accountKey);
        String hash = user.map(AppUser::getPasswordHash).orElse(dummyHash);
        boolean passwordOk = passwordEncoder.matches(request.password(), hash);
        if (user.isEmpty() || !passwordOk || !user.get().isEnabled()) {
            throttle.recordFailure(ip, accountKey);
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        throttle.recordSuccess(accountKey);
        return refreshTokens.issueNewFamily(user.get());
    }
}
