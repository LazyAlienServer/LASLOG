package org.las.log.poll;

import java.math.BigInteger;
import java.util.*;
import org.las.log.api.*;

/** All decision comparisons are exact; display rounding never feeds a governance conclusion. */
public final class PollResults {
    public record Result(long participation, List<PollMapper.Count> options, String conclusion) {}

    private final PollMapper polls;

    public PollResults(PollMapper polls) {
        this.polls = polls;
    }

    public Result calculate(PollMapper.Row poll) {
        long participation = polls.participation(poll.pollId());
        var counts = polls.totals(poll.pollId());
        String conclusion = null;
        if (poll.outcomeType().equals("DECISION")) {
            if (poll.quorum() != null && participation < poll.quorum()) conclusion = "NO_QUORUM";
            else {
                var options = polls.options(poll.pollId());
                UUID approve =
                        options.stream()
                                .filter(x -> x.label().equals("APPROVE"))
                                .findFirst()
                                .orElseThrow(
                                        () ->
                                                new ApiException(
                                                        ApiErrorCode
                                                                .AUTHORIZATION_STATE_UNAVAILABLE))
                                .optionId();
                long yes = 0, no = 0;
                for (var count : counts)
                    if (count.optionId().equals(approve)) yes = count.total();
                    else no = Math.addExact(no, count.total());
                if (yes == 0 && no == 0) conclusion = "FAILED";
                else if (poll.ratioNumerator() == null) conclusion = yes > no ? "PASSED" : "FAILED";
                else {
                    BigInteger left =
                            BigInteger.valueOf(yes)
                                    .multiply(BigInteger.valueOf(poll.ratioDenominator()));
                    BigInteger right =
                            BigInteger.valueOf(Math.addExact(yes, no))
                                    .multiply(BigInteger.valueOf(poll.ratioNumerator()));
                    conclusion = left.compareTo(right) >= 0 ? "PASSED" : "FAILED";
                }
            }
        }
        return new Result(participation, List.copyOf(counts), conclusion);
    }
}
