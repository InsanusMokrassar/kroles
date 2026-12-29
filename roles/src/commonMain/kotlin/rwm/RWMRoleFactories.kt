package dev.inmo.kroles.roles.rwm

import dev.inmo.kroles.roles.BaseRole


/**
 * Interprets the first two dots as delimiters without validating the prefix or flag characters.
 * For example, `documents..42` has empty rights, and `documents.r.a.b` has identifier `a.b`.
 *
 * @return The parsed role, or `null` if the first dot is absent or everything after it is blank.
 */
fun BaseRole.rwmRoleOrNull(): RWMRole? = RWMRole(this).takeIf { it.rightsStringNullable != null }
/**
 * Parses this role using the same rules as [rwmRoleOrNull].
 *
 * @throws IllegalArgumentException if the first dot is absent or everything after it is blank.
 */
fun BaseRole.rwmRoleOrThrow(): RWMRole = RWMRole(this).also {
    require(it.rightsStringNullable != null)
}

/**
 * Parses [role] as `prefix.rights[.identifier]`. Unknown flags and empty prefixes are accepted.
 *
 * @return The parsed role, or `null` if the first dot is absent or everything after it is blank.
 */
fun rwmRoleOrNull(role: String): RWMRole? = BaseRole(role).rwmRoleOrNull()
/**
 * Parses [role] using the same rules as [rwmRoleOrNull].
 *
 * @throws IllegalArgumentException if the first dot is absent or everything after it is blank.
 */
fun rwmRoleOrThrow(role: String): RWMRole = BaseRole(role).rwmRoleOrThrow()
