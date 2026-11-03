// SPDX-License-Identifier: Apache-2.0
/*
 * vss_volte_state - tell the modem whether a VoLTE call is active
 *
 * The stock F300S firmware (SK Telecom) sent RIL_REQUEST_SET_MODEM_INFO with
 * item LGE_MODEM_INFO_SKT_VTCALL_STATE (0x0006002D) and the value "1" when the
 * first VoLTE call became active and "0" when the last one ended (and "0" when
 * IMS started). Its qcril turned that into the LG VSS QMI request 0x0609
 * (set modem info). The CAF qcril we use has no VSS client, so this helper
 * sends the same QMI request itself through QCCI (libqmi_cci, IPC router).
 *
 * Usage: vss_volte_state [options] 1|0
 *        vss_volte_state -p          list the VSS services the modem offers
 *
 * The LG VSS service id differs between firmware families: the F300S KitKat
 * stack uses 500 (0x1F4), the libvss_common_idl.so in our vendor tree says 700
 * (0x2BC). The request 0x0609 is encoded identically in both IDL libraries, so
 * the helper copies the IDL service object from libvss_common_idl.so, sets the
 * service id it found on the modem and lets QCCI encode the message (-r sends
 * hand-built TLVs instead).
 *
 * Needs root or the net_raw group (IPC router sockets); runs from /vendor/bin
 * as a oneshot init service or from /data/local/tmp for tests.
 */

#include <dlfcn.h>
#include <errno.h>
#include <stdarg.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>

#include <android/log.h>

#define TAG "vss_volte_state"

#define VSS_SET_MODEM_INFO_MSG_ID 0x0609
#define LGE_MODEM_INFO_SKT_VTCALL_STATE 0x0006002Du
#define VSS_MODEM_INFO_MAX 1024

/* QCCI client error codes (qmi_client.h) */
#define QMI_NO_ERR 0
#define QMI_SERVICE_ERR (-2)

/* qmi_idl_type_of_message_type */
#define QMI_IDL_REQUEST 0
#define QMI_IDL_RESPONSE 1

/*
 * struct qmi_idl_service_object (qmi_idl_lib_internal.h). Layout checked
 * against the stock and our libvss_common_idl.so (48-byte object).
 */
struct qmi_idl_service_object {
    uint32_t library_version;
    uint32_t idl_version;
    uint32_t service_id;
    uint32_t max_msg_len;
    uint16_t n_msgs[3];
    const void *msgid_to_msg[3];
    const void *p_type_table;
    uint32_t idl_minor_version;
    const struct qmi_idl_service_object *parent_service_obj;
};
_Static_assert(sizeof(struct qmi_idl_service_object) == 48, "IDL service object layout");

/* vss_set_modem_info_req_msg_v02: TLV 0x01 item (u32), TLV 0x10 data (u16 length + bytes) */
struct vss_set_modem_info_req {
    uint32_t item;
    uint8_t data_valid;
    uint32_t data_len;
    uint8_t data[VSS_MODEM_INFO_MAX];
};
_Static_assert(sizeof(struct vss_set_modem_info_req) == 1036, "request c struct is 1036 bytes");

/* qmi_response_type_v01 (two 32-bit enums); response TLV 0x02 on the wire */
struct qmi_response {
    int32_t result;
    int32_t error;
};

typedef void *qmi_client_type;
typedef void (*qmi_ind_cb)(qmi_client_type, unsigned int, void *, unsigned int, void *);

typedef int (*get_service_list_fn)(const void *svc, void *info, unsigned int *num_entries,
                                   unsigned int *num_services);
typedef int (*client_init_fn)(void *info, const void *svc, qmi_ind_cb ind_cb, void *ind_cb_data,
                              void *os_params, qmi_client_type *handle);
typedef int (*send_msg_sync_fn)(qmi_client_type, unsigned int msg_id, void *req, unsigned int req_len,
                                void *resp, unsigned int resp_len, unsigned int timeout_ms);
typedef int (*send_raw_msg_sync_fn)(qmi_client_type, unsigned int msg_id, void *req,
                                    unsigned int req_len, void *resp, unsigned int resp_len,
                                    unsigned int *resp_recv_len, unsigned int timeout_ms);
typedef int (*client_release_fn)(qmi_client_type);
typedef int32_t (*c_struct_len_fn)(const void *svc, int msg_type, uint16_t msg_id, uint32_t *len);

static struct {
    get_service_list_fn get_service_list;
    client_init_fn client_init;
    send_msg_sync_fn send_msg_sync;
    send_raw_msg_sync_fn send_raw_msg_sync;
    client_release_fn client_release;
    c_struct_len_fn c_struct_len;
} qcci;

/*
 * The service object QCCI works with. It must stay valid for the lifetime of
 * the client, so it is a static copy whose service_id is set per lookup.
 */
static struct qmi_idl_service_object svc_obj;

/* qmi_service_info and qmi_client_os_params are opaque here: oversized, aligned buffers */
static uint64_t svc_info[64];
static uint64_t os_params[64];

static void msg(int prio, const char *fmt, ...) __attribute__((format(printf, 2, 3)));
static void msg(int prio, const char *fmt, ...) {
    char buf[512];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    fprintf(prio >= ANDROID_LOG_WARN ? stderr : stdout, "%s: %s\n", TAG, buf);
    __android_log_write(prio, TAG, buf);
}

static const char *qcci_err_name(int rc) {
    switch (rc) {
        case 0: return "QMI_NO_ERR";
        case -1: return "QMI_INTERNAL_ERR";
        case -2: return "QMI_SERVICE_ERR";
        case -3: return "QMI_TIMEOUT_ERR";
        case -4: return "QMI_EXTENDED_ERR";
        case -5: return "QMI_PORT_NOT_OPEN_ERR";
        case -13: return "QMI_MEMCOPY_ERROR";
        case -14: return "QMI_INVALID_TXN";
        case -15: return "QMI_CLIENT_ALLOC_FAILURE";
        case -16: return "QMI_CLIENT_TRANSPORT_ERR";
        case -17: return "QMI_CLIENT_PARAM_ERR";
        case -18: return "QMI_CLIENT_INVALID_CLNT";
        case -19: return "QMI_CLIENT_FW_NOT_UP";
        case -20: return "QMI_CLIENT_INVALID_SIG";
        case -21: return "QMI_XPORT_BUSY_ERR";
        default: return "?";
    }
}

static const char *qmi_err_name(int err) {
    switch (err) {
        case 0x00: return "NONE";
        case 0x01: return "MALFORMED_MSG";
        case 0x02: return "NO_MEMORY";
        case 0x03: return "INTERNAL";
        case 0x11: return "MISSING_ARG";
        case 0x13: return "ARG_TOO_LONG";
        case 0x30: return "INVALID_ARG";
        case 0x47: return "INVALID_QMI_CMD";
        case 0x5E: return "NOT_SUPPORTED";
        default: return "?";
    }
}

static void *open_lib(const char *name) {
    void *h = dlopen(name, RTLD_NOW | RTLD_GLOBAL);
    if (!h && name[0] != '/') {
        char path[256];
        snprintf(path, sizeof(path), "/vendor/lib/%s", name);
        h = dlopen(path, RTLD_NOW | RTLD_GLOBAL);
    }
    if (!h) msg(ANDROID_LOG_ERROR, "dlopen %s: %s", name, dlerror());
    return h;
}

static int load_qcci(void) {
    void *cci = open_lib("libqmi_cci.so");
    if (!cci) return -1;
    qcci.get_service_list = (get_service_list_fn)dlsym(cci, "qmi_client_get_service_list");
    qcci.client_init = (client_init_fn)dlsym(cci, "qmi_client_init");
    qcci.send_msg_sync = (send_msg_sync_fn)dlsym(cci, "qmi_client_send_msg_sync");
    qcci.send_raw_msg_sync = (send_raw_msg_sync_fn)dlsym(cci, "qmi_client_send_raw_msg_sync");
    qcci.client_release = (client_release_fn)dlsym(cci, "qmi_client_release");
    if (!qcci.get_service_list || !qcci.client_init || !qcci.send_msg_sync ||
        !qcci.send_raw_msg_sync || !qcci.client_release) {
        msg(ANDROID_LOG_ERROR, "libqmi_cci.so lacks a QCCI symbol: %s", dlerror());
        return -1;
    }
    /* optional sanity check of the IDL tables */
    void *encdec = open_lib("libqmi_encdec.so");
    if (encdec) qcci.c_struct_len = (c_struct_len_fn)dlsym(encdec, "qmi_idl_get_message_c_struct_len");
    return 0;
}

static int load_idl(const char *idl_lib) {
    void *idl = open_lib(idl_lib);
    if (!idl) return -1;
    const struct qmi_idl_service_object *src = dlsym(idl, "vss_qmi_idl_service_object_v02");
    if (!src) {
        msg(ANDROID_LOG_ERROR, "%s: no vss_qmi_idl_service_object_v02", idl_lib);
        return -1;
    }
    svc_obj = *src;
    msg(ANDROID_LOG_DEBUG, "IDL %s: service %u idl v%u.%u lib v%u max_msg_len %u", idl_lib,
        src->service_id, src->idl_version, src->idl_minor_version, src->library_version,
        src->max_msg_len);
    if (src->idl_version != 2) {
        msg(ANDROID_LOG_ERROR, "unexpected VSS IDL major version %u", src->idl_version);
        return -1;
    }
    if (qcci.c_struct_len) {
        uint32_t req_len = 0, resp_len = 0;
        int32_t r1 = qcci.c_struct_len(&svc_obj, QMI_IDL_REQUEST, VSS_SET_MODEM_INFO_MSG_ID, &req_len);
        int32_t r2 = qcci.c_struct_len(&svc_obj, QMI_IDL_RESPONSE, VSS_SET_MODEM_INFO_MSG_ID, &resp_len);
        if (r1 || r2 || req_len != sizeof(struct vss_set_modem_info_req) ||
            resp_len != sizeof(struct qmi_response)) {
            msg(ANDROID_LOG_ERROR, "IDL msg 0x%04x mismatch: rc %d/%d req %u resp %u",
                VSS_SET_MODEM_INFO_MSG_ID, r1, r2, req_len, resp_len);
            return -1;
        }
    }
    return 0;
}

/* Number of instances of service svc_id the modem registered (0: none) */
static unsigned int lookup(uint32_t svc_id, int *rc_out) {
    unsigned int num_entries = 1, num_services = 0;
    svc_obj.service_id = svc_id;
    memset(svc_info, 0, sizeof(svc_info));
    int rc = qcci.get_service_list(&svc_obj, svc_info, &num_entries, &num_services);
    if (rc_out) *rc_out = rc;
    if (rc != QMI_NO_ERR || num_entries < 1) return 0;
    return num_services;
}

static long now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec * 1000L + ts.tv_nsec / 1000000L;
}

static void put_le(uint8_t *p, uint32_t v, int n) {
    for (int i = 0; i < n; i++) p[i] = (uint8_t)(v >> (8 * i));
}

static void hex(const char *what, const uint8_t *p, unsigned int n) {
    char buf[3 * 64 + 1];
    unsigned int i, o = 0;
    for (i = 0; i < n && i < 64; i++) o += snprintf(buf + o, sizeof(buf) - o, "%02x ", p[i]);
    if (o) buf[o - 1] = 0; else buf[0] = 0;
    msg(ANDROID_LOG_DEBUG, "%s (%u bytes): %s", what, n, buf);
}

static int send_idl(qmi_client_type clnt, const char *value, unsigned int timeout_ms,
                    struct qmi_response *resp) {
    static struct vss_set_modem_info_req req;
    memset(&req, 0, sizeof(req));
    req.item = LGE_MODEM_INFO_SKT_VTCALL_STATE;
    req.data_valid = 1;
    req.data_len = (uint32_t)strlen(value);
    memcpy(req.data, value, req.data_len);
    return qcci.send_msg_sync(clnt, VSS_SET_MODEM_INFO_MSG_ID, &req, sizeof(req), resp, sizeof(*resp),
                              timeout_ms);
}

static int send_raw(qmi_client_type clnt, const char *value, unsigned int timeout_ms,
                    struct qmi_response *resp) {
    uint8_t req[32], rbuf[256];
    unsigned int n = 0, len = (unsigned int)strlen(value), rlen = 0;
    req[n++] = 0x01; put_le(req + n, 4, 2); n += 2;               /* TLV 0x01: item */
    put_le(req + n, LGE_MODEM_INFO_SKT_VTCALL_STATE, 4); n += 4;
    req[n++] = 0x10; put_le(req + n, 2 + len, 2); n += 2;         /* TLV 0x10: data */
    put_le(req + n, len, 2); n += 2;
    memcpy(req + n, value, len); n += len;
    hex("raw request", req, n);
    int rc = qcci.send_raw_msg_sync(clnt, VSS_SET_MODEM_INFO_MSG_ID, req, n, rbuf, sizeof(rbuf), &rlen,
                                    timeout_ms);
    if (rc != QMI_NO_ERR) return rc;
    hex("raw response", rbuf, rlen);
    resp->result = resp->error = -1;
    for (unsigned int o = 0; o + 3 <= rlen;) {
        unsigned int t = rbuf[o], l = rbuf[o + 1] | (rbuf[o + 2] << 8);
        if (o + 3 + l > rlen) break;
        if (t == 0x02 && l >= 4) {
            resp->result = rbuf[o + 3] | (rbuf[o + 4] << 8);
            resp->error = rbuf[o + 5] | (rbuf[o + 6] << 8);
        }
        o += 3 + l;
    }
    if (resp->result < 0) {
        msg(ANDROID_LOG_ERROR, "no result TLV in the response");
        return -1;
    }
    return QMI_NO_ERR;
}

static void usage(void) {
    fprintf(stderr,
            "usage: %s [-s service_id] [-t timeout_ms] [-w wait_ms] [-r] [-L idl_lib] 1|0\n"
            "       %s -p    list the LG VSS QMI services (500-511, 700-711)\n"
            "  -s  VSS service id (default: first found of 500, 700)\n"
            "  -t  response timeout, ms (default 5000)\n"
            "  -w  how long to wait for the service to appear, ms (default 3000)\n"
            "  -r  send hand-built TLVs (qmi_client_send_raw_msg_sync) instead of IDL encoding\n"
            "  -L  IDL library with vss_qmi_idl_service_object_v02 (default libvss_common_idl.so)\n",
            TAG, TAG);
}

int main(int argc, char **argv) {
    const char *idl_lib = "libvss_common_idl.so";
    long want_svc = -1;
    unsigned int timeout_ms = 5000, wait_ms = 3000;
    int raw = 0, probe = 0, opt;

    while ((opt = getopt(argc, argv, "s:t:w:rL:ph")) != -1) {
        switch (opt) {
            case 's': want_svc = strtol(optarg, NULL, 0); break;
            case 't': timeout_ms = (unsigned int)strtoul(optarg, NULL, 0); break;
            case 'w': wait_ms = (unsigned int)strtoul(optarg, NULL, 0); break;
            case 'r': raw = 1; break;
            case 'L': idl_lib = optarg; break;
            case 'p': probe = 1; break;
            default: usage(); return 1;
        }
    }
    const char *value = NULL;
    if (!probe) {
        if (optind != argc - 1 || (strcmp(argv[optind], "1") && strcmp(argv[optind], "0"))) {
            usage();
            return 1;
        }
        value = argv[optind];
    }

    if (load_qcci() || load_idl(idl_lib)) return 2;

    if (probe) {
        static const uint32_t bases[] = {500, 700};
        unsigned int found = 0;
        for (unsigned int b = 0; b < 2; b++)
            for (uint32_t s = bases[b]; s < bases[b] + 12; s++) {
                int rc;
                unsigned int n = lookup(s, &rc);
                if (n) {
                    msg(ANDROID_LOG_INFO, "service %u (0x%x): %u instance(s)", s, s, n);
                    found++;
                } else if (rc != QMI_NO_ERR && rc != QMI_SERVICE_ERR) {
                    msg(ANDROID_LOG_WARN, "service %u: lookup error %d %s", s, rc, qcci_err_name(rc));
                }
            }
        if (!found) msg(ANDROID_LOG_WARN, "no VSS service found (root or net_raw needed)");
        return found ? 0 : 3;
    }

    /* find the VSS service: the requested one, else 500 (F300S stock modem), else 700 */
    uint32_t cands[2] = {500, 700};
    unsigned int ncands = 2;
    if (want_svc >= 0) {
        cands[0] = (uint32_t)want_svc;
        ncands = 1;
    }
    uint32_t svc = 0;
    unsigned int ninst = 0;
    int rc = QMI_SERVICE_ERR;
    long deadline = now_ms() + wait_ms;
    for (;;) {
        for (unsigned int i = 0; i < ncands && !ninst; i++) {
            ninst = lookup(cands[i], &rc);
            if (ninst) svc = cands[i];
        }
        if (ninst || now_ms() >= deadline) break;
        usleep(200 * 1000);
    }
    if (!ninst) {
        msg(ANDROID_LOG_ERROR, "VSS service not found (last lookup rc %d %s)", rc, qcci_err_name(rc));
        return 3;
    }
    /* svc_info holds the first instance from the last successful lookup */
    svc_obj.service_id = svc;

    qmi_client_type clnt = NULL;
    rc = qcci.client_init(svc_info, &svc_obj, NULL, NULL, os_params, &clnt);
    if (rc != QMI_NO_ERR || !clnt) {
        msg(ANDROID_LOG_ERROR, "qmi_client_init(service %u) failed: %d %s", svc, rc, qcci_err_name(rc));
        return 4;
    }

    struct qmi_response resp = {-1, -1};
    long t0 = now_ms();
    rc = raw ? send_raw(clnt, value, timeout_ms, &resp) : send_idl(clnt, value, timeout_ms, &resp);
    long dt = now_ms() - t0;
    qcci.client_release(clnt);

    if (rc != QMI_NO_ERR) {
        msg(ANDROID_LOG_ERROR, "service %u msg 0x%04x item 0x%08x value \"%s\": send failed %d %s (%ld ms)",
            svc, VSS_SET_MODEM_INFO_MSG_ID, LGE_MODEM_INFO_SKT_VTCALL_STATE, value, rc,
            qcci_err_name(rc), dt);
        return 5;
    }
    int ok = resp.result == 0;
    msg(ok ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR,
        "service %u msg 0x%04x item 0x%08x value \"%s\" (%s): result %d error %d %s (%ld ms)", svc,
        VSS_SET_MODEM_INFO_MSG_ID, LGE_MODEM_INFO_SKT_VTCALL_STATE, value, raw ? "raw" : "idl",
        resp.result, resp.error, qmi_err_name(resp.error), dt);
    return ok ? 0 : 6;
}
