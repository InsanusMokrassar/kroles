package dev.inmo.kroles.repos

/**
 * Controls direct grants and revocations for the subject receiving a role. The policy does not
 * identify the caller or prevent changes to roles inherited by the subject.
 */
interface ReadProtectedRolesRepo {
    /**
     * Returns whether roles may currently be granted to the given [subject].
     */
    suspend fun allowInclude(subject: BaseRoleSubject): Boolean
    /**
     * Returns whether roles may currently be revoked from the given [subject].
     */
    suspend fun allowExclude(subject: BaseRoleSubject): Boolean

    /**
     * Protection policy that permits every include and exclude operation.
     */
    object AlwaysUnprotected : ReadProtectedRolesRepo {
        override suspend fun allowInclude(subject: BaseRoleSubject): Boolean {
            return true
        }
        override suspend fun allowExclude(subject: BaseRoleSubject): Boolean {
            return true
        }
    }
}

/**
 * Manages per-subject policy entries. Consult [ReadProtectedRolesRepo] for the permissions
 * resulting from a stored or absent entry.
 */
interface WriteProtectedRolesRepo {
    /**
     * Records a policy for [subject] with the given [allowInclude] flag.
     * The key-value implementation permits revocation whenever an entry exists.
     */
    suspend fun protect(subject: BaseRoleSubject, allowInclude: Boolean = true)
    /**
     * Removes the policy entry for [subject]. The key-value implementation denies both
     * grants and revocations for subjects without an entry.
     */
    suspend fun unprotect(subject: BaseRoleSubject)
}

/**
 * Full protection policy combining the read ([ReadProtectedRolesRepo]) and write ([WriteProtectedRolesRepo]) sides.
 */
interface ProtectedRolesRepo : ReadProtectedRolesRepo, WriteProtectedRolesRepo
