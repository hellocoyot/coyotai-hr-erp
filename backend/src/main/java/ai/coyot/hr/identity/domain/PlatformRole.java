package ai.coyot.hr.identity.domain;

/** What a person may do in the platform area, above all client companies. */
public enum PlatformRole {
    /** Everything, including plans, companies and the platform team. */
    ADMIN,
    /** Can look at companies and use "view as"; cannot change anything. */
    SUPPORT
}
