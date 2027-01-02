package fr.ensta.agoraenergie.market.model;

/**
 * Statut du cycle de vie d'une offre.
 *
 * <pre>
 *            fill partiel              fill du reste
 *  ACTIVE ─────────────────▶ PARTIALLY_FILLED ─────────────▶ FILLED
 *    │  │                          │   │
 *    │  └──────── fill total ──────┼───┼──────────────────▶ FILLED
 *    │                             │   │
 *    ├── cancel ──▶ CANCELLED ◀────┘   │
 *    └── expire ──▶ EXPIRED   ◀────────┘
 * </pre>
 * Les statuts {@link #ACTIVE} et {@link #PARTIALLY_FILLED} sont « ouverts » : l'offre est
 * présente dans le carnet d'ordres. Les autres statuts sont terminaux.
 */
public enum OfferStatus {
    /** Offre publiée, aucune quantité exécutée. */
    ACTIVE,
    /** Offre partiellement exécutée ; la quantité restante reste disponible dans le carnet. */
    PARTIALLY_FILLED,
    /** Offre entièrement exécutée. */
    FILLED,
    /** Offre annulée par son émetteur. */
    CANCELLED,
    /** Offre arrivée à expiration sans être entièrement exécutée. */
    EXPIRED;

    /**
     * @return {@code true} si l'offre peut encore être appariée (présente dans le carnet)
     */
    public boolean isOpen() {
        return this == ACTIVE || this == PARTIALLY_FILLED;
    }

    /**
     * @return {@code true} si le statut est définitif
     */
    public boolean isTerminal() {
        return !isOpen();
    }
}
