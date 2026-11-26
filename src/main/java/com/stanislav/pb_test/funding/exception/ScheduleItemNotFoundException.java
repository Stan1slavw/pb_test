package com.stanislav.pb_test.funding.exception;

import org.springframework.http.HttpStatus;

import com.stanislav.pb_test.common.exception.ApiException;

/** The funding request has no such schedule item. */
public class ScheduleItemNotFoundException extends ApiException {

    public ScheduleItemNotFoundException(long requestId, long itemId) {
        super(HttpStatus.NOT_FOUND, "SCHEDULE_ITEM_NOT_FOUND", "Schedule item " + itemId + " of funding request " + requestId + " not found");
    }
}
