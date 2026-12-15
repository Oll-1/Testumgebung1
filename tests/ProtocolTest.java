package de.guard.p02;
public final class ProtocolTest {
 static void check(int expected, int... values){
  byte[] b=new byte[values.length];for(int i=0;i<values.length;i++)b[i]=(byte)values[i];
  int got=Protocol.millivolts(b);if(got!=expected)throw new AssertionError("Expected "+expected+" got "+got);
 }
 static void packet(int expected,int a,int b,int c,int d){check(expected,3,a,b,c,d,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0);}
 public static void main(String[] args){
  packet(13369,0x39,0x34,0x95,0x34);
  packet(13378,0x42,0x34,0x95,0x34);
  packet(13371,0x3B,0x34,0x9B,0x34);
  packet(13365,0x35,0x34,0x76,0x34);
  check(13369,3,0x39,0x34,0x95,0x34);
  check(-1,3,0x39,0x34);
  check(-1,4,0x39,0x34,0x95,0x34);
  check(-1,3,0xff,0xff,0,0);
  System.out.println("P02 decoder tests passed (real 20-byte samples, 5-byte compatibility and invalid input)");
 }
}
