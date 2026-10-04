/*
 * Copyright (C) 2021 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.imsserviceentitlement;

import static com.android.imsserviceentitlement.entitlement.EntitlementConfiguration.ClientBehavior.NEEDS_TO_RESET;
import static com.android.imsserviceentitlement.entitlement.EntitlementConfiguration.ClientBehavior.VALID_DURING_VALIDITY;
import static com.android.imsserviceentitlement.ts43.Ts43Constants.EntitlementStatus;
import static com.android.imsserviceentitlement.ts43.Ts43Constants.EntitlementVersion.ENTITLEMENT_VERSION_TWO;
import static com.android.libraries.entitlement.ServiceEntitlementException.ERROR_HTTP_STATUS_NOT_SUCCESS;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.os.PersistableBundle;
import android.telephony.CarrierConfigManager;
import android.telephony.SubscriptionManager;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.runner.AndroidJUnit4;

import com.android.imsserviceentitlement.entitlement.EntitlementConfiguration;
import com.android.imsserviceentitlement.entitlement.EntitlementResult;
import com.android.imsserviceentitlement.ts43.Ts43VowifiStatus;
import com.android.imsserviceentitlement.utils.TelephonyUtils;
import com.android.libraries.entitlement.ServiceEntitlement;
import com.android.libraries.entitlement.ServiceEntitlementException;
import com.android.libraries.entitlement.ServiceEntitlementRequest;

import com.google.common.collect.ImmutableList;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.text.SimpleDateFormat;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

@RunWith(AndroidJUnit4.class)
public class ImsEntitlementApiTest {
    @Rule public final MockitoRule rule = MockitoJUnit.rule();

    @Spy private Context mContext = ApplicationProvider.getApplicationContext();

    @Mock private ServiceEntitlement mMockServiceEntitlement;
    @Mock private CarrierConfigManager mCarrierConfigManager;

    private PersistableBundle mCarrierConfig;

    private static final int SUB_ID = 1;
    private static final int ENTITLEMENT_VERSION = 2;
    private static final int RESPONSE_FORBIDDEN = 403;
    private static final String DEACTIVATE_IMS_ON_403_KEY =
            "imsserviceentitlement.deactivate_ims_on_403_bool";
    private static final String KEY_DEFAULT_SERVICE_ENTITLEMENT_STATUS_BOOL =
            "imsserviceentitlement.default_service_entitlement_status_bool";
    private static final String IGNORE_ECS_ERRORS_KEY =
            "imsserviceentitlement.ignore_ecs_errors_bool";
    private static final String RAW_XML =
            "<wap-provisioningdoc version=\"1.1\">"
                    + "  <characteristic type=\"VERS\">"
                    + "    <parm name=\"version\" value=\"1\"/>"
                    + "    <parm name=\"validity\" value=\"1728000\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"TOKEN\">"
                    + "    <parm name=\"token\" value=\"kZYfCEpSsMr88KZVmab5UsZVzl+nWSsX\"/>"
                    + "    <parm name=\"validity\" value=\"3600\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"APPLICATION\">"
                    + "    <parm name=\"AppID\" value=\"ap2004\"/>"
                    + "    <parm name=\"EntitlementStatus\" value=\"1\"/>"
                    + "  </characteristic>"
                    + "</wap-provisioningdoc>";
    private static final String RAW_XML_NEW_TOKEN =
            "<wap-provisioningdoc version=\"1.1\">"
                    + "  <characteristic type=\"VERS\">"
                    + "    <parm name=\"version\" value=\"1\"/>"
                    + "    <parm name=\"validity\" value=\"1728000\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"TOKEN\">"
                    + "    <parm name=\"token\" value=\"NEW_TOKEN\"/>"
                    + "    <parm name=\"validity\" value=\"3600\"/>"
                    + "  </characteristic>\n"
                    + "  <characteristic type=\"APPLICATION\">"
                    + "    <parm name=\"AppID\" value=\"ap2004\"/>"
                    + "    <parm name=\"EntitlementStatus\" value=\"1\"/>"
                    + "  </characteristic>"
                    + "</wap-provisioningdoc>";
    private static final String MULTIPLE_APPIDS_RAW_XML =
            "<wap-provisioningdoc version=\"1.1\">"
                    + "  <characteristic type=\"VERS\">"
                    + "    <parm name=\"version\" value=\"1\"/>"
                    + "    <parm name=\"validity\" value=\"1728000\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"TOKEN\">"
                    + "    <parm name=\"token\" value=\"kZYfCEpSsMr88KZVmab5UsZVzl+nWSsX\"/>"
                    + "    <parm name=\"validity\" value=\"3600\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"APPLICATION\">"
                    + "    <parm name=\"AppID\" value=\"ap2003\"/>"
                    + "    <parm name=\"EntitlementStatus\" value=\"1\"/>"
                    + "  </characteristic>\n"
                    + "  <characteristic type=\"APPLICATION\">"
                    + "    <parm name=\"AppID\" value=\"ap2004\"/>\n"
                    + "    <parm name=\"EntitlementStatus\" value=\"1\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"APPLICATION\">"
                    + "    <parm name=\"AppID\" value=\"ap2005\"/>"
                    + "    <parm name=\"EntitlementStatus\" value=\"1\"/>"
                    + "  </characteristic>"
                    + "</wap-provisioningdoc>";
    private static final String RAW_XML_NEED_TO_RESET =
            "<wap-provisioningdoc version=\"1.1\">"
                    + "  <characteristic type=\"VERS\">"
                    + "    <parm name=\"version\" value=\"0\"/>"
                    + "    <parm name=\"validity\" value=\"0\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"TOKEN\">"
                    + "    <parm name=\"token\" value=\"kZYfCEpSsMr88KZVmab5UsZVzl+nWSsX\"/>"
                    + "    <parm name=\"validity\" value=\"3600\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"APPLICATION\">"
                    + "    <parm name=\"AppID\" value=\"ap2004\"/>"
                    + "    <parm name=\"EntitlementStatus\" value=\"1\"/>"
                    + "  </characteristic>"
                    + "</wap-provisioningdoc>";
    private static final String RAW_XML_NEED_TO_RESET_EXCEPT_VERS =
            "<wap-provisioningdoc version=\"1.1\">"
                    + "  <characteristic type=\"VERS\">"
                    + "    <parm name=\"version\" value=\"-1\"/>"
                    + "    <parm name=\"validity\" value=\"-1\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"TOKEN\">"
                    + "    <parm name=\"token\" value=\"kZYfCEpSsMr88KZVmab5UsZVzl+nWSsX\"/>"
                    + "    <parm name=\"validity\" value=\"3600\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"APPLICATION\">"
                    + "    <parm name=\"AppID\" value=\"ap2004\"/>"
                    + "    <parm name=\"EntitlementStatus\" value=\"1\"/>"
                    + "  </characteristic>"
                    + "</wap-provisioningdoc>";
    private static final String RAW_XML_NEED_TO_RESET_EXCEPT_VERS_UNTIL_SETTING_ON =
            "<wap-provisioningdoc version=\"1.1\">"
                    + "  <characteristic type=\"VERS\">"
                    + "    <parm name=\"version\" value=\"-2\"/>"
                    + "    <parm name=\"validity\" value=\"-2\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"TOKEN\">"
                    + "    <parm name=\"token\" value=\"kZYfCEpSsMr88KZVmab5UsZVzl+nWSsX\"/>"
                    + "    <parm name=\"validity\" value=\"3600\"/>"
                    + "  </characteristic>"
                    + "  <characteristic type=\"APPLICATION\">"
                    + "    <parm name=\"AppID\" value=\"ap2004\"/>"
                    + "    <parm name=\"EntitlementStatus\" value=\"1\"/>"
                    + "  </characteristic>"
                    + "</wap-provisioningdoc>";

    private final EntitlementConfiguration mEntitlementConfiguration =
            new EntitlementConfiguration(ApplicationProvider.getApplicationContext(), SUB_ID);

    private ImsEntitlementApi mImsEntitlementApi;

    @Before
    public void setUp() {
        setImsProvisioningBool(true);
        setDefaultStatus(false);
        setIgnoreEcsErrors(false);
        mEntitlementConfiguration.reset();
    }

    @After
    public void tearDown() {
        mCarrierConfig = null;
    }

    @Test
    public void checkEntitlementStatus_verifyVowifiStatus() throws Exception {
        setImsProvisioningBool(false);
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        eq(ImmutableList.of(ServiceEntitlement.APP_VOWIFI)), any()))
                .thenReturn(RAW_XML);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result.getVowifiStatus().vowifiEntitled()).isTrue();
    }

    @Test
    public void checkEntitlementStatus_verifyImsAppsStatus() throws Exception {
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        eq(
                                ImmutableList.of(
                                        ServiceEntitlement.APP_VOWIFI,
                                        ServiceEntitlement.APP_VOLTE,
                                        ServiceEntitlement.APP_SMSOIP)),
                        any()))
                .thenReturn(MULTIPLE_APPIDS_RAW_XML);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result.getVowifiStatus().vowifiEntitled()).isTrue();
        assertThat(result.getVolteStatus().isActive()).isTrue();
        assertThat(result.getSmsoveripStatus().isActive()).isTrue();
    }

    @Test
    public void checkEntitlementStatus_responseWithVersZero_resetConfiguration() throws Exception {
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        eq(
                                ImmutableList.of(
                                        ServiceEntitlement.APP_VOWIFI,
                                        ServiceEntitlement.APP_VOLTE,
                                        ServiceEntitlement.APP_SMSOIP)),
                        any()))
                .thenReturn(RAW_XML_NEED_TO_RESET);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(mEntitlementConfiguration.getRawXml()).isEqualTo(null);
        verifyDefaultEntitlementResult(result, false);
    }

    @Test
    public void checkEntitlementStatus_responseWithVersMinusOne_resetConfiguration()
            throws Exception {
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        eq(
                                ImmutableList.of(
                                        ServiceEntitlement.APP_VOWIFI,
                                        ServiceEntitlement.APP_VOLTE,
                                        ServiceEntitlement.APP_SMSOIP)),
                        any()))
                .thenReturn(RAW_XML_NEED_TO_RESET_EXCEPT_VERS);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(mEntitlementConfiguration.getRawXml())
                .isEqualTo(EntitlementConfiguration.RAW_XML_VERS_MINUS_ONE);
        verifyDefaultEntitlementResult(result, false);
    }

    @Test
    public void checkEntitlementStatus_responseWithVersMinusTwo_resetConfiguration()
            throws Exception {
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        eq(
                                ImmutableList.of(
                                        ServiceEntitlement.APP_VOWIFI,
                                        ServiceEntitlement.APP_VOLTE,
                                        ServiceEntitlement.APP_SMSOIP)),
                        any()))
                .thenReturn(RAW_XML_NEED_TO_RESET_EXCEPT_VERS_UNTIL_SETTING_ON);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(mEntitlementConfiguration.getRawXml())
                .isEqualTo(EntitlementConfiguration.RAW_XML_VERS_MINUS_TWO);
        verifyDefaultEntitlementResult(result, false);
    }

    @Test
    public void checkEntitlementStatus_defaultEnabledAndResponseWithVersZero_resetConfiguration()
            throws Exception {
        setDefaultStatus(true);
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        eq(
                                ImmutableList.of(
                                        ServiceEntitlement.APP_VOWIFI,
                                        ServiceEntitlement.APP_VOLTE,
                                        ServiceEntitlement.APP_SMSOIP)),
                        any()))
                .thenReturn(RAW_XML_NEED_TO_RESET);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(mEntitlementConfiguration.getRawXml()).isEqualTo(null);
        verifyDefaultEntitlementResult(result, true);
    }

    @Test
    public void
            checkEntitlementStatus_defaultEnabledAndResponseWithVersMinusOne_resetConfiguration()
                    throws Exception {
        setupImsEntitlementApi(mEntitlementConfiguration);
        setDefaultStatus(true);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        eq(
                                ImmutableList.of(
                                        ServiceEntitlement.APP_VOWIFI,
                                        ServiceEntitlement.APP_VOLTE,
                                        ServiceEntitlement.APP_SMSOIP)),
                        any()))
                .thenReturn(RAW_XML_NEED_TO_RESET_EXCEPT_VERS);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(mEntitlementConfiguration.getRawXml())
                .isEqualTo(EntitlementConfiguration.RAW_XML_VERS_MINUS_ONE);
        verifyDefaultEntitlementResult(result, true);
    }

    @Test
    public void
            checkEntitlementStatus_defaultEnabledAndResponseWithVersMinusTwo_resetConfiguration()
                    throws Exception {
        setupImsEntitlementApi(mEntitlementConfiguration);
        setDefaultStatus(true);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        eq(
                                ImmutableList.of(
                                        ServiceEntitlement.APP_VOWIFI,
                                        ServiceEntitlement.APP_VOLTE,
                                        ServiceEntitlement.APP_SMSOIP)),
                        any()))
                .thenReturn(RAW_XML_NEED_TO_RESET_EXCEPT_VERS_UNTIL_SETTING_ON);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(mEntitlementConfiguration.getRawXml())
                .isEqualTo(EntitlementConfiguration.RAW_XML_VERS_MINUS_TWO);
        verifyDefaultEntitlementResult(result, true);
    }

    @Test
    public void checkEntitlementStatus_verifyConfigs() throws Exception {
        setImsProvisioningBool(false);
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        eq(ImmutableList.of(ServiceEntitlement.APP_VOWIFI)), any()))
                .thenReturn(RAW_XML);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(mEntitlementConfiguration.getRawXml()).isEqualTo(RAW_XML);
        assertThat(mEntitlementConfiguration.getToken().get())
                .isEqualTo("kZYfCEpSsMr88KZVmab5UsZVzl+nWSsX");
        assertThat(mEntitlementConfiguration.getTokenValidity()).isEqualTo(3600);
        assertThat(mEntitlementConfiguration.entitlementValidation())
                .isEqualTo(VALID_DURING_VALIDITY);
    }

    @Test
    public void checkEntitlementStatus_resultNull_verifyVowifiStatusAndConfigs() throws Exception {
        setImsProvisioningBool(false);
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        eq(ImmutableList.of(ServiceEntitlement.APP_VOWIFI)), any()))
                .thenReturn(null);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNull();
        assertThat(mEntitlementConfiguration.getRawXml()).isEqualTo(null);
        assertThat(mEntitlementConfiguration.getToken().isPresent()).isFalse();
        assertThat(mEntitlementConfiguration.getTokenValidity()).isEqualTo(0);
        assertThat(mEntitlementConfiguration.entitlementValidation()).isEqualTo(NEEDS_TO_RESET);
    }

    @Test
    public void checkEntitlementStatus_httpResponse511_dataStoreReset() throws Exception {
        setImsProvisioningBool(false);
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION, RAW_XML);
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        eq(ImmutableList.of(ServiceEntitlement.APP_VOWIFI)), any()))
                .thenThrow(
                        new ServiceEntitlementException(
                                ERROR_HTTP_STATUS_NOT_SUCCESS, 511, "Invalid connection response"));

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(mEntitlementConfiguration.getRawXml()).isNull();
        assertThat(result).isNull();
    }

    @Test
    public void checkEntitlementStatus_simResetDuringResponse_doesNotRepopulateCache() throws Exception {
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(anyList(), any())).thenAnswer(invocation -> {
            new EntitlementConfiguration(mContext, SUB_ID).reset();
            return RAW_XML_NEW_TOKEN;
        });
        assertThat(mImsEntitlementApi.checkEntitlementStatus()).isNull();
        assertThat(mEntitlementConfiguration.getRawXml()).isNull();
        assertThat(mEntitlementConfiguration.getToken().isPresent()).isFalse();
    }

    @Test
    public void checkEntitlementStatus_cancelledDuringResponse_preservesCache() throws Exception {
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION, RAW_XML);
        setupImsEntitlementApi(mEntitlementConfiguration);
        java.util.concurrent.atomic.AtomicBoolean current = new java.util.concurrent.atomic.AtomicBoolean(true);
        when(mMockServiceEntitlement.queryEntitlementStatus(anyList(), any())).thenAnswer(invocation -> {
            current.set(false);
            return RAW_XML_NEW_TOKEN;
        });
        assertThat(mImsEntitlementApi.checkEntitlementStatus(current::get)).isNull();
        assertThat(mEntitlementConfiguration.getRawXml()).isEqualTo(RAW_XML);
    }

    @Test
    public void checkEntitlementStatus_oldExpiredTokenResponse_doesNotResetReplacement() throws Exception {
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION, RAW_XML);
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(anyList(), any())).thenAnswer(invocation -> {
            new EntitlementConfiguration(mContext, SUB_ID).update(ENTITLEMENT_VERSION, RAW_XML_NEW_TOKEN);
            throw new ServiceEntitlementException(ERROR_HTTP_STATUS_NOT_SUCCESS, 511, "test-only");
        });
        assertThat(mImsEntitlementApi.checkEntitlementStatus()).isNull();
        assertThat(mEntitlementConfiguration.getRawXml()).isEqualTo(RAW_XML_NEW_TOKEN);
        verify(mMockServiceEntitlement, org.mockito.Mockito.times(1)).queryEntitlementStatus(anyList(), any());
    }

    @Test
    public void checkEntitlementStatus_retryCannotAdoptReplacementGeneration() throws Exception {
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION, RAW_XML);
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(anyList(), any())).thenThrow(
                new ServiceEntitlementException(ERROR_HTTP_STATUS_NOT_SUCCESS, 511, "test-only"));
        java.util.concurrent.atomic.AtomicBoolean replace = new java.util.concurrent.atomic.AtomicBoolean(true);
        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus(() -> {
            if (mEntitlementConfiguration.getRawXml() == null && replace.getAndSet(false)) {
                new EntitlementConfiguration(mContext, SUB_ID).update(ENTITLEMENT_VERSION, RAW_XML_NEW_TOKEN);
            }
            return true;
        });
        assertThat(result).isNull();
        assertThat(mEntitlementConfiguration.getRawXml()).isEqualTo(RAW_XML_NEW_TOKEN);
        verify(mMockServiceEntitlement, org.mockito.Mockito.times(1)).queryEntitlementStatus(anyList(), any());
    }

    @Test
    public void checkEntitlementStatus_acceptedResultExpiresOnReset() throws Exception {
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(anyList(), any())).thenReturn(RAW_XML);
        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();
        assertThat(result).isNotNull();
        assertThat(mImsEntitlementApi.isResultCurrent(result)).isTrue();
        new EntitlementConfiguration(mContext, SUB_ID).reset();
        assertThat(mImsEntitlementApi.isResultCurrent(result)).isFalse();
    }

    @Test
    public void checkEntitlementStatus_invalidVersionValidity_preservesCache() throws Exception {
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION, RAW_XML);
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(anyList(), any())).thenReturn(
                RAW_XML.replace("value=\"1728000\"", "value=\"-5\""));
        assertThat(mImsEntitlementApi.checkEntitlementStatus()).isNull();
        assertThat(mEntitlementConfiguration.getRawXml()).isEqualTo(RAW_XML);
    }

    @Test
    public void checkEntitlementStatus_httpResponse511_fullAuthnDone() throws Exception {
        setImsProvisioningBool(false);
        setupImsEntitlementApi(mEntitlementConfiguration);
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION, RAW_XML);
        // While perform fast-authn, throws exception with code 511
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        ImmutableList.of(ServiceEntitlement.APP_VOWIFI),
                        authenticationRequest("kZYfCEpSsMr88KZVmab5UsZVzl+nWSsX")))
                .thenThrow(
                        new ServiceEntitlementException(
                                ERROR_HTTP_STATUS_NOT_SUCCESS, 511, "Invalid connection response"));
        // While perform full-authn, return the result
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        ImmutableList.of(ServiceEntitlement.APP_VOWIFI),
                        authenticationRequest(null)))
                .thenReturn(RAW_XML_NEW_TOKEN);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNotNull();
        assertThat(mEntitlementConfiguration.getToken().get()).isEqualTo("NEW_TOKEN");
    }

    @Test
    public void checkEntitlementStatus_httpResponse503WithDateTime_returnsRetryAfter()
            throws Exception {
        setImsProvisioningBool(false);
        setupImsEntitlementApi(mEntitlementConfiguration);
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION, RAW_XML);
        Clock fixedClock = Clock.fixed(Instant.ofEpochSecond(0), ZoneOffset.UTC);
        ImsEntitlementApi.sClock = fixedClock;

        // While perform fast-authn, throws exception with code 503
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        ImmutableList.of(ServiceEntitlement.APP_VOWIFI),
                        authenticationRequest("kZYfCEpSsMr88KZVmab5UsZVzl+nWSsX")))
                .thenThrow(
                        new ServiceEntitlementException(
                                ERROR_HTTP_STATUS_NOT_SUCCESS,
                                503,
                                getDateTimeAfter(120, fixedClock),
                                "Invalid connection response"));

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNotNull();
        assertThat(result.getRetryAfterSeconds()).isEqualTo(120);
    }

    @Test
    public void checkEntitlementStatus_httpResponse503WithNumericValue_returnsRetryAfter()
            throws Exception {
        setImsProvisioningBool(false);
        setupImsEntitlementApi(mEntitlementConfiguration);
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION, RAW_XML);
        // While perform fast-authn, throws exception with code 503
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        ImmutableList.of(ServiceEntitlement.APP_VOWIFI),
                        authenticationRequest("kZYfCEpSsMr88KZVmab5UsZVzl+nWSsX")))
                .thenThrow(
                        new ServiceEntitlementException(
                                ERROR_HTTP_STATUS_NOT_SUCCESS,
                                503,
                                "120",
                                "Invalid connection response"));

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNotNull();
        assertThat(result.getRetryAfterSeconds()).isEqualTo(120);
    }

    @Test
    public void checkEntitlementStatus_httpResponse503WithLongRetryAfter_cappedAtOneDay()
            throws Exception {
        setImsProvisioningBool(false);
        setupImsEntitlementApi(mEntitlementConfiguration);
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION, RAW_XML);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                ImmutableList.of(ServiceEntitlement.APP_VOWIFI),
                authenticationRequest("kZYfCEpSsMr88KZVmab5UsZVzl+nWSsX")))
                .thenThrow(
                        new ServiceEntitlementException(
                                ERROR_HTTP_STATUS_NOT_SUCCESS,
                                503,
                                "315360000",
                                "Invalid connection response"));

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNotNull();
        assertThat(result.getRetryAfterSeconds())
                .isEqualTo(ImsEntitlementApi.MAX_RETRY_AFTER_SECONDS);
        assertThat(mEntitlementConfiguration.retryDelayMillis())
                .isAtMost(ImsEntitlementApi.MAX_RETRY_AFTER_SECONDS * 1000);
    }

    @Test
    public void checkEntitlementStatus_invalidSubId_resultNull() {
        ImsEntitlementApi imsEntitlementApi =
                new ImsEntitlementApi(mContext, SubscriptionManager.INVALID_SUBSCRIPTION_ID);

        EntitlementResult result = imsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNull();
    }

    @Test
    public void checkEntitlementStatus_ignoreEcsErrorsTrue_exceptionOccurs_returnsDefaultEntitled()
            throws Exception {
        setIgnoreEcsErrors(true);
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        ArgumentMatchers.<ImmutableList<String>>any(),
                        any(ServiceEntitlementRequest.class)))
                .thenThrow(
                        new ServiceEntitlementException(
                                ERROR_HTTP_STATUS_NOT_SUCCESS, 500, "Server Error"));

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNotNull();
        verifyDefaultEntitledResult(result);
    }

    @Test
    public void checkEntitlementStatus_ignoreEcsErrorsFalse_exceptionOccurs_returnsNull()
            throws Exception {
        setIgnoreEcsErrors(false);
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        ArgumentMatchers.<ImmutableList<String>>any(),
                        any(ServiceEntitlementRequest.class)))
                .thenThrow(
                        new ServiceEntitlementException(
                                ERROR_HTTP_STATUS_NOT_SUCCESS, 500, "Server Error"));

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNull();
    }

    @Test
    public void checkEntitlementStatus_ignoreEcsErrorsTrue_noException_returnsXmlResult()
            throws Exception {
        setIgnoreEcsErrors(true);
        setupImsEntitlementApi(mEntitlementConfiguration);
        when(mMockServiceEntitlement.queryEntitlementStatus(
                        ArgumentMatchers.<ImmutableList<String>>any(),
                        any(ServiceEntitlementRequest.class)))
                .thenReturn(MULTIPLE_APPIDS_RAW_XML);

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNotNull();
        assertThat(result.getVowifiStatus().vowifiEntitled()).isTrue();
        assertThat(result.getVolteStatus().isActive()).isTrue();
        assertThat(result.getSmsoveripStatus().isActive()).isTrue();
    }

    private void setIgnoreEcsErrors(boolean ignore) {
        initializeCarrierConfig();
        mCarrierConfig.putBoolean(IGNORE_ECS_ERRORS_KEY, ignore);
    }

    private void verifyDefaultEntitledResult(EntitlementResult result) {
        assertThat(result.getVowifiStatus().entitlementStatus())
                .isEqualTo(EntitlementStatus.ENABLED);
        assertThat(result.getVowifiStatus().tcStatus())
                .isEqualTo(Ts43VowifiStatus.TcStatus.NOT_REQUIRED);
        assertThat(result.getVowifiStatus().addrStatus())
                .isEqualTo(Ts43VowifiStatus.AddrStatus.NOT_REQUIRED);
        assertThat(result.getVowifiStatus().provStatus())
                .isEqualTo(Ts43VowifiStatus.ProvStatus.NOT_REQUIRED);

        assertThat(result.getVolteStatus().entitlementStatus())
                .isEqualTo(EntitlementStatus.ENABLED);
        assertThat(result.getSmsoveripStatus().entitlementStatus())
                .isEqualTo(EntitlementStatus.ENABLED);

        assertThat(result.getVonrStatus().homeEntitlementStatus())
                .isEqualTo(EntitlementStatus.INCOMPATIBLE);
        assertThat(result.getVonrStatus().roamingEntitlementStatus())
                .isEqualTo(EntitlementStatus.INCOMPATIBLE);
    }

    @Test
    public void checkEntitlementStatus_http403_flagTrue_deactivatesServices() throws Exception {
        setImsProvisioningBool(false);
        setDeactivateImsOn403Bool(true);
        setupImsEntitlementApi(mEntitlementConfiguration);

        when(mMockServiceEntitlement.queryEntitlementStatus(
                        ArgumentMatchers.<ImmutableList<String>>any(),
                        any(ServiceEntitlementRequest.class)))
                .thenThrow(
                        new ServiceEntitlementException(
                                ERROR_HTTP_STATUS_NOT_SUCCESS, RESPONSE_FORBIDDEN, "Forbidden"));

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNotNull();
        assertThat(result.getVowifiStatus().vowifiEntitled()).isFalse();
        assertThat(result.getVolteStatus().isActive()).isFalse();
        assertThat(result.getSmsoveripStatus().isActive()).isFalse();
        assertThat(result.getVonrStatus().isHomeActive()).isFalse();
        assertThat(result.getVonrStatus().isRoamingActive()).isFalse();
        assertThat(mEntitlementConfiguration.getRawXml())
                .isEqualTo(EntitlementConfiguration.RAW_XML_VERS_MINUS_THREE);
    }

    @Test
    public void checkEntitlementStatus_http403_flagFalse_doesNotDeactivate() throws Exception {
        setImsProvisioningBool(false);
        setDeactivateImsOn403Bool(false);
        setupImsEntitlementApi(mEntitlementConfiguration);

        when(mMockServiceEntitlement.queryEntitlementStatus(
                        ArgumentMatchers.<ImmutableList<String>>any(),
                        any(ServiceEntitlementRequest.class)))
                .thenThrow(
                        new ServiceEntitlementException(
                                ERROR_HTTP_STATUS_NOT_SUCCESS, RESPONSE_FORBIDDEN, "Forbidden"));

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNull();
    }

    @Test
    public void checkEntitlementStatus_http403_flagNotSet_doesNotDeactivate() throws Exception {
        setImsProvisioningBool(false);
        initializeCarrierConfig();
        setupImsEntitlementApi(mEntitlementConfiguration);

        when(mMockServiceEntitlement.queryEntitlementStatus(
                        ArgumentMatchers.<ImmutableList<String>>any(),
                        any(ServiceEntitlementRequest.class)))
                .thenThrow(
                        new ServiceEntitlementException(
                                ERROR_HTTP_STATUS_NOT_SUCCESS, RESPONSE_FORBIDDEN, "Forbidden"));

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNull();
    }

    @Test
    public void checkEntitlementStatus_otherError_flagTrue_doesNotDeactivate() throws Exception {
        setImsProvisioningBool(false);
        setDeactivateImsOn403Bool(true);
        setupImsEntitlementApi(mEntitlementConfiguration);

        when(mMockServiceEntitlement.queryEntitlementStatus(
                        ArgumentMatchers.<ImmutableList<String>>any(),
                        any(ServiceEntitlementRequest.class)))
                .thenThrow(
                        new ServiceEntitlementException(
                                ERROR_HTTP_STATUS_NOT_SUCCESS, 500, "Internal Server Error"));

        EntitlementResult result = mImsEntitlementApi.checkEntitlementStatus();

        assertThat(result).isNull();
    }

    private void setDeactivateImsOn403Bool(boolean value) {
        initializeCarrierConfig();
        mCarrierConfig.putBoolean(DEACTIVATE_IMS_ON_403_KEY, value);
    }

    @Test
    public void pollingReconcilesStopInstructionWithoutCarrierAuthentication() throws Exception {
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION_TWO,
                EntitlementConfiguration.RAW_XML_VERS_MINUS_ONE);
        setupImsEntitlementApi(mEntitlementConfiguration);
        EntitlementResult result = mImsEntitlementApi.checkPollingEntitlementStatus(() -> true);
        assertThat(result).isNotNull();
        assertThat(mImsEntitlementApi.isResultCurrent(result)).isTrue();
        verify(mMockServiceEntitlement, never()).queryEntitlementStatus(org.mockito.ArgumentMatchers.<String>anyList(), any());
        verifyDefaultEntitlementResult(result, false);
    }

    @Test
    public void canceledPollingCannotConsumeCachedStopInstruction() throws Exception {
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION_TWO,
                EntitlementConfiguration.RAW_XML_VERS_MINUS_TWO);
        setupImsEntitlementApi(mEntitlementConfiguration);
        assertThat(mImsEntitlementApi.checkPollingEntitlementStatus(() -> false)).isNull();
        verify(mMockServiceEntitlement, never()).queryEntitlementStatus(org.mockito.ArgumentMatchers.<String>anyList(), any());
    }

    @Test
    public void storedPollingResultReappliesValidConfigurationWithoutCarrierAuthentication()
            throws Exception {
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION_TWO, MULTIPLE_APPIDS_RAW_XML);
        setupImsEntitlementApi(mEntitlementConfiguration);
        EntitlementResult result = mImsEntitlementApi.storedPollingEntitlementStatus(
                () -> true, Duration.ofDays(1));
        assertThat(result).isNotNull();
        assertThat(mImsEntitlementApi.isResultCurrent(result)).isTrue();
        assertThat(result.getVolteStatus().isActive()).isTrue();
        assertThat(result.getSmsoveripStatus().isActive()).isTrue();
        verify(mMockServiceEntitlement, never()).queryEntitlementStatus(org.mockito.ArgumentMatchers.<String>anyList(), any());
    }

    @Test
    public void storedPollingResultExpiresAfterMaximumAge() throws Exception {
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION_TWO, MULTIPLE_APPIDS_RAW_XML);
        setupImsEntitlementApi(mEntitlementConfiguration);
        assertThat(mImsEntitlementApi.storedPollingEntitlementStatus(() -> true, Duration.ZERO))
                .isNull();
        verify(mMockServiceEntitlement, never()).queryEntitlementStatus(org.mockito.ArgumentMatchers.<String>anyList(), any());
    }

    @Test
    public void storedPollingResultIgnoresResetOrCanceledState() throws Exception {
        setupImsEntitlementApi(mEntitlementConfiguration);
        assertThat(mImsEntitlementApi.storedPollingEntitlementStatus(() -> true, Duration.ofDays(1)))
                .isNull();
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION_TWO,
                EntitlementConfiguration.RAW_XML_VERS_MINUS_ONE);
        assertThat(mImsEntitlementApi.storedPollingEntitlementStatus(() -> true, Duration.ofDays(1)))
                .isNull();
        mEntitlementConfiguration.update(ENTITLEMENT_VERSION_TWO, MULTIPLE_APPIDS_RAW_XML);
        assertThat(mImsEntitlementApi.storedPollingEntitlementStatus(() -> false, Duration.ofDays(1)))
                .isNull();
        verify(mMockServiceEntitlement, never()).queryEntitlementStatus(org.mockito.ArgumentMatchers.<String>anyList(), any());
    }

    private ServiceEntitlementRequest authenticationRequest(String token) {
        ServiceEntitlementRequest.Builder requestBuilder = ServiceEntitlementRequest.builder();
        if (token != null) {
            requestBuilder.setAuthenticationToken(token);
        }
        requestBuilder.setEntitlementVersion(String.valueOf(ENTITLEMENT_VERSION_TWO) + ".0");
        requestBuilder.setAcceptContentType(ServiceEntitlementRequest.ACCEPT_CONTENT_TYPE_XML);
        return requestBuilder.build();
    }

    private void setupImsEntitlementApi(EntitlementConfiguration entitlementConfiguration) {
        mImsEntitlementApi =
                new ImsEntitlementApi(
                        mContext,
                        SUB_ID,
                        TelephonyUtils.isImsProvisioningRequired(mContext, SUB_ID),
                        mMockServiceEntitlement,
                        entitlementConfiguration);
    }

    private void setImsProvisioningBool(boolean provisioning) {
        initializeCarrierConfig();
        mCarrierConfig.putBoolean(
                CarrierConfigManager.ImsServiceEntitlement.KEY_IMS_PROVISIONING_BOOL, provisioning);
    }

    private void setDefaultStatus(Boolean defaultStatus) {
        initializeCarrierConfig();
        mCarrierConfig.putBoolean(KEY_DEFAULT_SERVICE_ENTITLEMENT_STATUS_BOOL, defaultStatus);
    }

    private void initializeCarrierConfig() {
        if (mCarrierConfig == null) {
            mCarrierConfig = new PersistableBundle();
            when(mCarrierConfigManager.getConfigForSubId(SUB_ID)).thenReturn(mCarrierConfig);
            when(mContext.getSystemService(Context.CARRIER_CONFIG_SERVICE))
                    .thenReturn(mCarrierConfigManager);
        }
    }

    private String getDateTimeAfter(long seconds, Clock fixedClock) {
        SimpleDateFormat dateFormat =
                new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US);
        dateFormat.setTimeZone(TimeZone.getTimeZone("GMT"));
        return dateFormat.format(Date.from(fixedClock.instant().plusSeconds(seconds)));
    }

    private void verifyDefaultEntitlementResult(EntitlementResult result, boolean isActive) {
        assertThat(result.getVowifiStatus().vowifiEntitled()).isEqualTo(isActive);
        assertThat(result.getVowifiStatus().serverDataMissing()).isEqualTo(false);
        assertThat(result.getVowifiStatus().inProgress()).isEqualTo(false);
        assertThat(result.getVolteStatus().isActive()).isEqualTo(isActive);
        assertThat(result.getVonrStatus().isHomeActive()).isEqualTo(isActive);
        assertThat(result.getVonrStatus().isRoamingActive()).isEqualTo(isActive);
        assertThat(result.getSmsoveripStatus().isActive()).isEqualTo(isActive);
    }
}
