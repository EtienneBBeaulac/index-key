package io.github.etiennebbeaulac.indexkey;

import java.util.List;
final class Budget {
    public static void main(String[] args) {
        var budget=new ScanBudget(List.of());
        for(int t=0;t<5000;t+=1000) budget=((ScanBudget.Start)budget.attempt(t)).next();
        for(int t=5000;t<31000;t++)
            if(!budget.attempt(t).equals(new ScanBudget.Delay(31000-t))) throw new AssertionError(t);
        var next=((ScanBudget.Start)budget.attempt(31000)).next();
        if(!next.attempt(31001).equals(new ScanBudget.Delay(999))) throw new AssertionError();
        if(!(next.attempt(62000) instanceof ScanBudget.Start)) throw new AssertionError();
        System.out.println("Scan budget boundaries passed");
    }
}
