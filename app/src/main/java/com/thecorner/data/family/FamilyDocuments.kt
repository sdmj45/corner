package com.thecorner.data.family

import com.google.firebase.Timestamp
import com.thecorner.core.security.FamilyKeyMaterial
import com.thecorner.domain.family.Family
import com.thecorner.domain.family.FamilyInvite
import com.thecorner.domain.family.FamilyMember
import com.thecorner.domain.family.FamilyRole
import java.time.Instant

/**
 * Field names of the remote documents, and the conversions to and from them.
 *
 * Collected in one place because these strings are a contract shared with the
 * security rules: renaming a field here without renaming it in
 * `firestore.rules` silently turns a validated write into a rejected one.
 */
object FamilyDocuments {

    const val COLLECTION_FAMILIES = "families"
    const val COLLECTION_MEMBERS = "members"
    const val COLLECTION_CARDS = "cards"
    const val COLLECTION_TRANSACTIONS = "transactions"
    const val COLLECTION_TOMBSTONES = "tombstones"
    const val COLLECTION_INVITES = "invites"

    const val FIELD_NAME = "name"
    const val FIELD_CREATED_BY = "createdBy"
    const val FIELD_CREATED_AT = "createdAt"
    const val FIELD_KEY_MATERIAL = "keyMaterial"
    const val FIELD_SALT = "saltBase64"
    const val FIELD_ITERATIONS = "iterations"
    const val FIELD_VERIFIER = "verifier"

    const val FIELD_DISPLAY_NAME = "displayName"
    const val FIELD_ROLE = "role"
    const val FIELD_JOINED_AT = "joinedAt"
    const val FIELD_INVITE_CODE = "inviteCode"

    const val FIELD_FAMILY_ID = "familyId"
    const val FIELD_FAMILY_NAME = "familyName"
    const val FIELD_EXPIRES_AT = "expiresAt"

    fun familyPayload(name: String, createdBy: String, keyMaterial: FamilyKeyMaterial) = mapOf(
        FIELD_NAME to name,
        FIELD_CREATED_BY to createdBy,
        FIELD_CREATED_AT to Timestamp.now(),
        FIELD_KEY_MATERIAL to keyMaterialPayload(keyMaterial),
    )

    fun keyMaterialPayload(keyMaterial: FamilyKeyMaterial) = mapOf(
        FIELD_SALT to keyMaterial.saltBase64,
        FIELD_ITERATIONS to keyMaterial.iterations,
        FIELD_VERIFIER to keyMaterial.verifier,
    )

    fun memberPayload(
        displayName: String,
        role: FamilyRole,
        inviteCode: String? = null,
    ): Map<String, Any> = buildMap {
        put(FIELD_DISPLAY_NAME, displayName)
        put(FIELD_ROLE, role.wireValue)
        put(FIELD_JOINED_AT, Timestamp.now())
        // Only present when joining through an invitation: the rules read it
        // to confirm the code, and it is meaningless for the founder.
        inviteCode?.let { put(FIELD_INVITE_CODE, it) }
    }

    fun invitePayload(
        familyId: String,
        familyName: String,
        createdBy: String,
        keyMaterial: FamilyKeyMaterial,
        expiresAt: Instant,
    ) = mapOf(
        FIELD_FAMILY_ID to familyId,
        FIELD_FAMILY_NAME to familyName,
        FIELD_CREATED_BY to createdBy,
        FIELD_EXPIRES_AT to Timestamp(expiresAt.epochSecond, expiresAt.nano),
        // Carried by the invitation so the guest can check their passphrase
        // BEFORE joining. The security rules deny reading the family document
        // to anyone who is not already a member, so there is nowhere else to
        // read it from — and admitting a member who then cannot decrypt
        // anything would be a worse outcome.
        //
        // Nothing secret is disclosed: salt, iteration count and verifier are
        // public parameters, and whoever holds this code can join the family
        // and read them legitimately anyway.
        FIELD_KEY_MATERIAL to keyMaterialPayload(keyMaterial),
    )

    fun readKeyMaterial(raw: Map<*, *>?): FamilyKeyMaterial? {
        val salt = raw?.get(FIELD_SALT) as? String ?: return null
        val iterations = (raw[FIELD_ITERATIONS] as? Number)?.toInt() ?: return null
        val verifier = raw[FIELD_VERIFIER] as? String ?: return null
        return FamilyKeyMaterial(saltBase64 = salt, iterations = iterations, verifier = verifier)
    }

    fun readFamily(id: String, data: Map<String, Any?>?): Family? {
        data ?: return null
        val keyMaterial = readKeyMaterial(data[FIELD_KEY_MATERIAL] as? Map<*, *>) ?: return null
        return Family(
            id = id,
            name = data[FIELD_NAME] as? String ?: "",
            createdBy = data[FIELD_CREATED_BY] as? String ?: "",
            createdAt = (data[FIELD_CREATED_AT] as? Timestamp)?.toInstant() ?: Instant.EPOCH,
            keyMaterial = keyMaterial,
        )
    }

    fun readMember(uid: String, data: Map<String, Any?>?): FamilyMember? {
        data ?: return null
        return FamilyMember(
            uid = uid,
            displayName = data[FIELD_DISPLAY_NAME] as? String ?: "",
            role = FamilyRole.fromWire(data[FIELD_ROLE] as? String),
            joinedAt = (data[FIELD_JOINED_AT] as? Timestamp)?.toInstant() ?: Instant.EPOCH,
        )
    }

    fun readInvite(code: String, data: Map<String, Any?>?): Pair<FamilyInvite, FamilyKeyMaterial>? {
        data ?: return null
        val familyId = data[FIELD_FAMILY_ID] as? String ?: return null
        val keyMaterial = readKeyMaterial(data[FIELD_KEY_MATERIAL] as? Map<*, *>) ?: return null
        val invite = FamilyInvite(
            code = code,
            familyId = familyId,
            familyName = data[FIELD_FAMILY_NAME] as? String ?: "",
            createdBy = data[FIELD_CREATED_BY] as? String ?: "",
            expiresAt = (data[FIELD_EXPIRES_AT] as? Timestamp)?.toInstant() ?: Instant.EPOCH,
        )
        return invite to keyMaterial
    }

    private fun Timestamp.toInstant(): Instant = Instant.ofEpochSecond(seconds, nanoseconds.toLong())
}
