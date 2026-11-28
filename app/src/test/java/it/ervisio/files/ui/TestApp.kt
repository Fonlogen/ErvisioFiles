package it.ervisio.files.ui

import it.ervisio.files.ErvisioApp
import it.ervisio.files.data.PlainSecretBox
import it.ervisio.files.data.SecretBox

class TestApp : ErvisioApp() {
    override fun createSecretBox(): SecretBox = PlainSecretBox()
}
