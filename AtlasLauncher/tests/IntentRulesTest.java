package io.newman.atlas;
public class IntentRulesTest {
 public static void main(String[] args){
  if(!IntentRules.validWeb("https://example.com/a"))throw new AssertionError();
  for(String s:new String[]{"intent://test","file:///etc/passwd","https://user@example.com","javascript:alert(1)","https:///bad"})if(IntentRules.validWeb(s))throw new AssertionError(s);
  if(IntentRules.columns(1)!=3||IntentRules.columns(9)!=6)throw new AssertionError();
  System.out.println("IntentRules checks passed");
 }
}
