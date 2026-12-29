package dev.inmo.kroles.repos.kv.protected_roles

import dev.inmo.kroles.repos.BaseRoleSubject
import dev.inmo.kroles.repos.WriteProtectedRolesRepo
import dev.inmo.micro_utils.repos.WriteKeyValueRepo
import dev.inmo.micro_utils.repos.set
import dev.inmo.micro_utils.repos.unset

/**
 * Mutating [WriteProtectedRolesRepo] implementation backed by a key-value store.
 *
 * Stores the inclusion flag used by [ReadKeyValueProtectedRolesRepo]. That reader permits
 * revocation whenever the subject has an entry, regardless of the flag.
 *
 * @param protectedKeyValueRepo Underlying store mapping each protected subject to its inclusion flag.
 */
class WriteKeyValueProtectedRolesRepo(
    private val protectedKeyValueRepo: WriteKeyValueRepo<BaseRoleSubject, Boolean>
) : WriteProtectedRolesRepo {
    /**
     * Creates or replaces the entry for [subject], enabling revocations with the matching reader.
     *
     * @param allowInclude Whether the subject may still have roles included while protected.
     */
    override suspend fun protect(subject: BaseRoleSubject, allowInclude: Boolean) {
        protectedKeyValueRepo.set(subject, allowInclude)
    }

    /**
     * Deletes [subject]'s entry. [ReadKeyValueProtectedRolesRepo] then denies both operations.
     */
    override suspend fun unprotect(subject: BaseRoleSubject) {
        protectedKeyValueRepo.unset(subject)
    }
}
