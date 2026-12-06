package com.evan.batterydirect;

public final class ReadingAgeTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public static void main(String[] args) {
        long received = 12_000L;
        for (int seconds=0; seconds<=8; seconds++)
            check(ReadingAge.label(received+1000L*seconds,received).equals(seconds+"s ago"),
                "age advances even while no response arrives");
        check(ReadingAge.label(received+8000L,received+8000L).equals("0s ago"),
            "a new successful reading resets the age");
        check(ReadingAge.fresh(received+34_999,received),"fresh before stale threshold");
        check(!ReadingAge.fresh(received+35_000,received),"stale without another response");
        check(ReadingAge.label(received+60_000,received).equals("1m ago"),"minutes after 60 seconds");
        check(ReadingAge.label(received-1,received).equals("0s ago"),"does not display a negative age");
        System.out.println("Reading age tests passed");
    }
}
