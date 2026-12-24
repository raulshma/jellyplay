package com.raulshma.jellyplay.core.testfixtures

import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

/**
 * Android's platform `DocumentBuilderFactoryImpl` in miniature, for JVM lanes:
 * namespace awareness and `expandEntityReferences` are the only switches it
 * takes. XInclude throws [UnsupportedOperationException], every SAX/Xerces
 * feature [ParserConfigurationException], every attribute
 * [IllegalArgumentException] — the JDK factory accepts them all, so a parser
 * that hardens itself behind those calls passes every JVM test and then
 * returns nothing on a device. [rejected] records each switch in the order
 * it was attempted.
 *
 * Parsing itself is delegated to the JDK factory configured the way Android
 * would be, so assertions can run on real field values.
 */
class AndroidPlatformDocumentBuilderFactory : DocumentBuilderFactory() {
    val rejected = mutableListOf<String>()
    private var namespaceAware = false
    private var validating = false
    private var expandEntityReferences = true

    override fun newDocumentBuilder(): DocumentBuilder =
        DocumentBuilderFactory.newInstance()
            .apply {
                isNamespaceAware = namespaceAware
                isExpandEntityReferences = expandEntityReferences
            }
            .newDocumentBuilder()

    override fun setAttribute(name: String, value: Any?): Nothing = reject(name, ::IllegalArgumentException)

    override fun getAttribute(name: String): Nothing = reject(name, ::IllegalArgumentException)

    override fun setFeature(name: String, value: Boolean): Nothing = reject(name, ::ParserConfigurationException)

    override fun getFeature(name: String): Nothing = reject(name, ::ParserConfigurationException)

    override fun setXIncludeAware(state: Boolean): Nothing = reject("XInclude", ::UnsupportedOperationException)

    override fun isXIncludeAware(): Boolean = false

    override fun setNamespaceAware(aware: Boolean) {
        namespaceAware = aware
    }

    override fun isNamespaceAware(): Boolean = namespaceAware

    override fun setValidating(validating: Boolean) {
        this.validating = validating
    }

    override fun isValidating(): Boolean = validating

    override fun setExpandEntityReferences(expand: Boolean) {
        expandEntityReferences = expand
    }

    override fun isExpandEntityReferences(): Boolean = expandEntityReferences

    private fun reject(name: String, failure: (String) -> Exception): Nothing {
        rejected += name
        throw failure(name)
    }
}
