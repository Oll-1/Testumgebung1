package de.guard.p02;
final class Protocol {
 static final int HANDLE=0x25;
 static int millivolts(byte[] b){if(b==null||b.length!=5)return -1;int mv=(b[1]&255)|((b[2]&255)<<8);return mv>0&&mv<=40000?mv:-1;}
}