package com.boxaro.numbering;

public enum DocType {
    PO("PO"),
    SO("SO"),
    INV("INV"),
    PAY("PAY"),
    SR("SR"),
    PR("PR"),
    ST("ST"),
    SA("SA"),
    CN("CN");

    private final String prefix;

    DocType(String prefix) {
        this.prefix = prefix;
    }

    public String prefix() {
        return prefix;
    }
}
