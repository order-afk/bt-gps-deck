package app.btgpsdeck.core

/** What the deck and `:radio` have to agree on. Everything else goes through Android's own media sessions. */
object OwnRadio {
    const val PACKAGE = "app.btgpsdeck.radio"
    const val DECK_PACKAGE = "app.btgpsdeck.deck"

    /** In the extras of the radio's session: the name of a [Trouble]. Missing: all is well. */
    const val TROUBLE = "app.btgpsdeck.radio.TROUBLE"

    /** Why nothing is heard although the radio is on. It goes on trying by itself. */
    enum class Trouble { NO_NETWORK, STATION }
}
