package dev.break1nbad.requiem.psi

interface TrustedHostReq : NamedElement {

    val host: Host?

    val port: Port?
}
