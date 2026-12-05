package org.example.controller;

import org.example.model.Party;

/** One-shot customer preselection for the existing Create Sale screen. */
public final class CustomerSaleContext {
    private static Integer customerId;
    private static Party selectedParty;
    private CustomerSaleContext(){}
    public static synchronized void select(int id){customerId=id; selectedParty=null;}
    public static synchronized void seedParty(Party party){
        if (party != null) {
            selectedParty = party;
            customerId = party.getId();
        }
    }
    public static synchronized void select(Party party){
        selectedParty=party;
        customerId=party==null?null:party.getId();
    }
    public static synchronized Integer consume(){
        Integer v=customerId;
        customerId=null;
        selectedParty=null;
        return v;
    }
    public static synchronized Party consumeParty(){
        Party party=selectedParty;
        selectedParty=null;
        customerId=null;
        return party;
    }
    public static synchronized void clear(){customerId=null; selectedParty=null;}
}
