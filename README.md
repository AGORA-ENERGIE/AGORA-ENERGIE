# AGORA-ENERGIE
Java OpenSDK 21.0.2

Travail:
MATHEUS: NetworkZone, CommunityMember, ResidentialProsumer, ProfessionalProsumer, Contract, FixedContract, VariableContract, CommunityContract.

IRVING: EnergyMarket, Offer, Transaction, TransactionStatus, PricingStrategy, FixedPricing, AuctionPricing, DynamicPricing, InvalidOfferException, InsufficientBalanceException, GridCapacityException, ExpiredContractException.

HAMZA: Negotiable, Producer, Consumer, Storable, Controllable, Equipment, ProductionUnit, StorageUnit, LoadUnit, LoadProductionUnit.

GUSTAVO : SolarPanel, WindTurbine, HomeBattery, ElectricVehicleV2G, ProgrammableAppliance, WashingMachine, WaterHeater, CommunityManager, CLI

## Prérequis
Maven doit utiliser Java 21. Vérifier avec `mvn -v`.
Si une autre version s'affiche : `export JAVA_HOME=<chemin vers votre JDK 21>`

## Documentation

- [Module Energy Market](docs/energy-market/README.md) : fonctionnement, persistance, choix techniques
- [Connecter les autres modules au marché](docs/energy-market/INTEGRATION.md)
- [Brancher une interface JavaFX](docs/energy-market/JAVAFX.md)
