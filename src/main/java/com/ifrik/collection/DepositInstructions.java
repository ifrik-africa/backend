package com.ifrik.collection;

import java.util.List;

/** Points et comptes de collecte du pays d'origine d'un transfert. */
public record DepositInstructions(String country, String countryName, List<CollectionPointView> points, boolean demo,
        String demoNotice) {
}
