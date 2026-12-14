package com.ifrik.shared;

/**
 * Implémenté par chaque module qui possède des données, seulement avec le profil « demo » (ADR 0002).
 * La remise à zéro appelle les implémentations dans l'ordre croissant de {@link #demoResetOrder()},
 * c'est-à-dire dans l'ordre inverse des dépendances, dans une seule transaction.
 */
public interface DemoResettable {

    int demoResetOrder();

    void resetForDemo();
}
