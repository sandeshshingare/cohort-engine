package com.cred.cohort.common.exception;

import java.util.UUID;

public class CohortNotFoundException extends CohortEngineException {

    public CohortNotFoundException(UUID cohortId) {
        super("COHORT_NOT_FOUND", "Cohort not found: " + cohortId);
    }

    public CohortNotFoundException(String cohortName) {
        super("COHORT_NOT_FOUND", "Cohort not found: " + cohortName);
    }
}

