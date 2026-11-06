package com.thecorner.domain.family

import com.thecorner.core.security.FamilyKeyMaterial
import java.time.Instant

/** A member's role. Only the role decides what is allowed, never the device. */
enum class FamilyRole {
    /** Founder: may remove a member. Cannot be removed. */
    OWNER,

    MEMBER,
    ;

    /** Value sent to remote storage; frozen, independent of the Kotlin name. */
    val wireValue: String get() = if (this == OWNER) "owner" else "member"

    companion object {
        fun fromWire(value: String?): FamilyRole =
            if (value == "owner") OWNER else MEMBER
    }
}

/**
 * A family sharing one set of cards.
 *
 * [keyMaterial] holds the public derivation parameters of the family key:
 * neither the passphrase nor the key appears there, and the server never
 * receives either.
 */
data class Family(
    val id: String,
    val name: String,
    val createdBy: String,
    val createdAt: Instant,
    val keyMaterial: FamilyKeyMaterial,
)

data class FamilyMember(
    /** Account identifier, assigned by the authentication service. */
    val uid: String,
    val displayName: String,
    val role: FamilyRole,
    val joinedAt: Instant,
) {
    val isOwner: Boolean get() = role == FamilyRole.OWNER
}

/**
 * An invitation to join a family.
 *
 * The [code] is a bearer token: anyone who knows it can get in. It is
 * therefore short-lived, meant to be passed hand to hand (message, spoken
 * aloud) and never published. Its lifetime is bounded server-side by the
 * security rules, not only by the application.
 */
data class FamilyInvite(
    val code: String,
    val familyId: String,
    val familyName: String,
    val createdBy: String,
    val expiresAt: Instant,
) {
    fun isExpired(now: Instant): Boolean = !expiresAt.isAfter(now)
}
