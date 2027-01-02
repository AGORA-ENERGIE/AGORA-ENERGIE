# Connecter les autres modules au marché

Chaque module fournit un **adaptateur** : une petite classe qui implémente une interface de `market.ports`
et délègue aux classes existantes. Ni le marché ni vos classes n'ont besoin d'être modifiés.

| Module | Interface à implémenter | Rôle |
|---|---|---|
| Membres | `MarketParticipant` | Identité, solde, débit, crédit |
| Équipements | `EnergyAvailabilityProvider` | Énergie disponible, réservation |
| Réseau | `GridCapacityProvider` | Capacité, autorisation, pertes |
| Contrats | `ContractValidator` | Validité des contrats |
| Interface / CLI | `MarketEventListener` (facultatif) | Notifications |

## Règles communes

- L'identifiant d'un participant est **le même dans tous les modules**.
- Énergie en kWh, montants en euros, toujours en `BigDecimal` côté marché.
- Les adaptateurs peuvent être appelés depuis plusieurs threads : protéger les données partagées.
- `debit` ne modifie rien s'il échoue.
- `reserveEnergy` bloque l'énergie ; elle est ensuite soit consommée (`confirmReservation`), soit rendue
  (`releaseReservation`).
- `confirmReservation` doit échouer **sans rien consommer** si l'énergie ne peut pas être livrée : l'acheteur
  est alors remboursé.
- Un adaptateur ne doit pas appeler `MarketService`.

## Exemples d'adaptateurs

Ils sont écrits pour les classes de la branche `feat/equipments-simulation-cli` (`CommunityMember`, `Contract`,
`NetworkZone`, `StorageUnit`). À placer dans `integration.adapters` une fois les branches fusionnées.

### Membres

```java
package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.market.ports.MarketParticipant;
import fr.ensta.agoraenergie.model.member.CommunityMember;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class CommunityMemberAdapter implements MarketParticipant {

    private final CommunityMember member;

    public CommunityMemberAdapter(CommunityMember member) {
        this.member = member;
    }

    @Override
    public String getParticipantId() {
        return member.getId();
    }

    @Override
    public BigDecimal getBalance() {
        synchronized (member) {
            return BigDecimal.valueOf(member.getBalance()).setScale(2, RoundingMode.HALF_UP);
        }
    }

    @Override
    public void debit(BigDecimal amount) throws InsufficientBalanceException {
        synchronized (member) {
            BigDecimal balance = getBalance();
            if (balance.compareTo(amount) < 0) {
                throw new InsufficientBalanceException(getParticipantId(), amount, balance);
            }
            member.updateBalance(-amount.doubleValue());
        }
    }

    @Override
    public void credit(BigDecimal amount) {
        synchronized (member) {
            member.updateBalance(amount.doubleValue());
        }
    }
}
```

`CommunityMember` stocke son solde en `double`. L'arrondi au centime compense les imprécisions, mais passer ce
champ en `BigDecimal` serait plus sûr.

### Contrats

```java
package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.ports.ContractValidator;
import fr.ensta.agoraenergie.model.member.CommunityMember;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;

public final class MemberContractValidator implements ContractValidator {

    private final Map<String, CommunityMember> members;

    public MemberContractValidator(Map<String, CommunityMember> members) {
        this.members = members;
    }

    @Override
    public boolean hasValidContract(String participantId, Instant at) {
        CommunityMember member = members.get(participantId);
        return member != null
                && !member.getContract().isExpired(LocalDateTime.ofInstant(at, ZoneId.systemDefault()));
    }
}
```

Redéfinir aussi `validateTradeConditions` pour ajouter des règles sur un échange précis (volume maximal, etc.).

### Réseau

```java
package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.ports.GridCapacityProvider;
import fr.ensta.agoraenergie.model.member.CommunityMember;
import fr.ensta.agoraenergie.model.network.NetworkZone;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

public final class NetworkZoneAdapter implements GridCapacityProvider {

    private final NetworkZone zone;
    private final Map<String, CommunityMember> members;
    private final BigDecimal maxTransferKwh;

    public NetworkZoneAdapter(NetworkZone zone, Map<String, CommunityMember> members, BigDecimal maxTransferKwh) {
        this.zone = zone;
        this.members = members;
        this.maxTransferKwh = maxTransferKwh;
    }

    @Override
    public BigDecimal getAvailableTransitCapacity(String fromId, String toId) {
        return maxTransferKwh;
    }

    @Override
    public boolean canTransfer(String fromId, String toId, BigDecimal quantity) {
        return members.containsKey(fromId) && members.containsKey(toId);
    }

    @Override
    public BigDecimal computeLosses(String fromId, String toId, BigDecimal quantity) {
        double distance = zone.getDistance(members.get(fromId), members.get(toId));
        return BigDecimal.valueOf(zone.calculateLineLoss(quantity.doubleValue(), distance))
                .setScale(3, RoundingMode.HALF_UP);
    }
}
```

`NetworkZone` n'a pas encore de notion de capacité : la limite est donc passée au constructeur.

### Équipements

```java
package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.exception.InsufficientEnergyException;
import fr.ensta.agoraenergie.market.ports.EnergyAvailabilityProvider;
import fr.ensta.agoraenergie.model.equipment.Equipment;
import fr.ensta.agoraenergie.model.equipment.StorageUnit;
import fr.ensta.agoraenergie.model.member.CommunityMember;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Vend l'énergie stockée dans les batteries actives des membres. */
public final class StorageEnergyProvider implements EnergyAvailabilityProvider {

    private static final class Reservation {
        private final String memberId;
        private final BigDecimal quantity;

        private Reservation(String memberId, BigDecimal quantity) {
            this.memberId = memberId;
            this.quantity = quantity;
        }
    }

    private final Map<String, CommunityMember> members;
    private final Map<String, Reservation> reservations = new HashMap<>();

    public StorageEnergyProvider(Map<String, CommunityMember> members) {
        this.members = members;
    }

    @Override
    public synchronized BigDecimal getAvailableEnergy(String participantId) {
        double stored = 0;
        for (StorageUnit unit : storageUnits(participantId)) {
            stored += unit.getStorageLevel();
        }
        BigDecimal available = BigDecimal.valueOf(stored).setScale(3, RoundingMode.DOWN);
        for (Reservation r : reservations.values()) {
            if (r.memberId.equals(participantId)) {
                available = available.subtract(r.quantity);
            }
        }
        return available.max(BigDecimal.ZERO);
    }

    @Override
    public synchronized String reserveEnergy(String participantId, BigDecimal quantity)
            throws InsufficientEnergyException {
        BigDecimal available = getAvailableEnergy(participantId);
        if (available.compareTo(quantity) < 0) {
            throw new InsufficientEnergyException(participantId, quantity, available);
        }
        String id = "RES-" + UUID.randomUUID();
        reservations.put(id, new Reservation(participantId, quantity));
        return id;
    }

    @Override
    public synchronized void confirmReservation(String reservationId) {
        Reservation r = find(reservationId);
        double missing = r.quantity.doubleValue();
        Map<StorageUnit, Double> delivered = new HashMap<>();
        for (StorageUnit unit : storageUnits(r.memberId)) {
            double energy = unit.discharge(missing);
            delivered.put(unit, energy);
            missing -= energy;
        }
        if (missing > 0.0005) {                       // livraison incomplète : tout remettre en place
            delivered.forEach(StorageUnit::store);
            throw new IllegalStateException("Énergie non livrable par " + r.memberId);
        }
        reservations.remove(reservationId);
    }

    @Override
    public synchronized void releaseReservation(String reservationId) {
        find(reservationId);
        reservations.remove(reservationId);
    }

    private Reservation find(String reservationId) {
        Reservation r = reservations.get(reservationId);
        if (r == null) {
            throw new IllegalArgumentException("Réservation inconnue : " + reservationId);
        }
        return r;
    }

    private List<StorageUnit> storageUnits(String participantId) {
        List<StorageUnit> units = new ArrayList<>();
        CommunityMember member = members.get(participantId);
        if (member != null) {
            for (Equipment equipment : member.getEquipments()) {
                if (equipment instanceof StorageUnit && equipment.isActive()) {
                    units.add((StorageUnit) equipment);
                }
            }
        }
        return units;
    }
}
```

Cet exemple suppose que `store` et `discharge` n'ont pas de pertes de rendement. La production directe (panneaux,
éoliennes) n'est pas vendue tant qu'elle n'est pas stockée.

## Assemblage

```java
MarketService market = MarketService.builder()
        .energyProvider(new StorageEnergyProvider(members))
        .gridProvider(new NetworkZoneAdapter(zone, members, new BigDecimal("50")))
        .contractValidator(new MemberContractValidator(members))
        .build();
market.start();
for (CommunityMember member : members.values()) {
    market.registerParticipant(new CommunityMemberAdapter(member));   // à chaque lancement
}
```

## Étapes de fusion

1. Fusionner la branche `feat/equipments-simulation-cli`.
2. Supprimer son marché provisoire (`model.market`) et ses exceptions en double (`model.exception`). Son code
   indique déjà qu'il sera remplacé par ce module.
3. Retirer les usages de `model.market.Offer` dans `Negotiable` et `CommunityMember` : un membre publie une offre
   avec `market.createSellOffer(member.getId(), …)`.
4. Ajouter les quatre adaptateurs et l'assemblage ci-dessus.
5. Vérifier que `module-info.java` conserve les `exports` des deux branches, puis lancer `./mvnw test`.
