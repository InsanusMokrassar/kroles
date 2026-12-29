package dev.inmo.kroles.repos.kv.protected_roles

import dev.inmo.kroles.repos.BaseRoleSubject
import dev.inmo.kroles.repos.ProtectedRolesRepo
import dev.inmo.kroles.repos.ReadProtectedRolesRepo
import dev.inmo.kroles.repos.WriteProtectedRolesRepo
import dev.inmo.micro_utils.repos.KeyValueRepo
import dev.inmo.micro_utils.repos.ReadKeyValueRepo

/**
 * Combined read/write [ProtectedRolesRepo] implementation backed by a key-value store.
 *
 * [ReadKeyValueProtectedRolesRepo] and [WriteKeyValueProtectedRolesRepo] share the same store.
 * A missing entry denies both operations. [WriteKeyValueProtectedRolesRepo.protect] permits
 * revocation and controls inclusion with the stored flag. [WriteKeyValueProtectedRolesRepo.unprotect]
 * removes the entry, denying both operations again.
 *
 * @param protectedKeyValueRepo Underlying store mapping each protected subject to its inclusion flag.
 */
class KeyValueProtectedRolesRepo(
    private val protectedKeyValueRepo: KeyValueRepo<BaseRoleSubject, Boolean>
) : ReadProtectedRolesRepo by ReadKeyValueProtectedRolesRepo(protectedKeyValueRepo),
    WriteProtectedRolesRepo by WriteKeyValueProtectedRolesRepo(protectedKeyValueRepo),
    ProtectedRolesRepo
