// SPDX-License-Identifier: Apache-2.0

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

#define QMI_NO_ERR 0
#define QMI_SERVICE_ERR (-2)

#define QMI_IDL_REQUEST 0
#define QMI_IDL_RESPONSE 1

/* 500 on the F300S modem, 700 in libvss_common_idl.so */
static const uint32_t kVssServiceIds[] = {500, 700};

enum exit_code {
    EXIT_OK = 0,
    EXIT_USAGE = 1,
    EXIT_LOAD_FAILED = 2,
    EXIT_NO_SERVICE = 3,
    EXIT_CLIENT_INIT_FAILED = 4,
    EXIT_SEND_FAILED = 5,
    EXIT_MODEM_ERROR = 6,
};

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

struct vss_set_modem_info_req {
    uint32_t item;
    uint8_t data_valid;
    uint32_t data_len;
    uint8_t data[VSS_MODEM_INFO_MAX];
};
_Static_assert(sizeof(struct vss_set_modem_info_req) == 1036, "request c struct is 1036 bytes");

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
typedef int (*client_release_fn)(qmi_client_type);
typedef int32_t (*c_struct_len_fn)(const void *svc, int msg_type, uint16_t msg_id, uint32_t *len);

static struct {
    get_service_list_fn get_service_list;
    client_init_fn client_init;
    send_msg_sync_fn send_msg_sync;
    client_release_fn client_release;
    c_struct_len_fn c_struct_len;
} qcci;

/* QCCI keeps a pointer to the service object for the client's lifetime. */
static struct qmi_idl_service_object svc_obj;

/* qmi_service_info and qmi_client_os_params are opaque here: oversized, aligned buffers */
static uint64_t svc_info[64];
static uint64_t os_params[64];

static void log_msg(int prio, const char *fmt, ...) __attribute__((format(printf, 2, 3)));
static void log_msg(int prio, const char *fmt, ...) {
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
    if (!h) log_msg(ANDROID_LOG_ERROR, "dlopen %s: %s", name, dlerror());
    return h;
}

static int load_qcci(void) {
    void *cci = open_lib("libqmi_cci.so");
    if (!cci) return -1;
    qcci.get_service_list = (get_service_list_fn)dlsym(cci, "qmi_client_get_service_list");
    qcci.client_init = (client_init_fn)dlsym(cci, "qmi_client_init");
    qcci.send_msg_sync = (send_msg_sync_fn)dlsym(cci, "qmi_client_send_msg_sync");
    qcci.client_release = (client_release_fn)dlsym(cci, "qmi_client_release");
    if (!qcci.get_service_list || !qcci.client_init || !qcci.send_msg_sync ||
        !qcci.client_release) {
        log_msg(ANDROID_LOG_ERROR, "libqmi_cci.so lacks a QCCI symbol: %s", dlerror());
        return -1;
    }
    void *encdec = open_lib("libqmi_encdec.so");
    if (encdec) qcci.c_struct_len = (c_struct_len_fn)dlsym(encdec, "qmi_idl_get_message_c_struct_len");
    return 0;
}

static int load_idl(const char *idl_lib) {
    void *idl = open_lib(idl_lib);
    if (!idl) return -1;
    const struct qmi_idl_service_object *src = dlsym(idl, "vss_qmi_idl_service_object_v02");
    if (!src) {
        log_msg(ANDROID_LOG_ERROR, "%s: no vss_qmi_idl_service_object_v02", idl_lib);
        return -1;
    }
    svc_obj = *src;
    log_msg(ANDROID_LOG_DEBUG, "IDL %s: service %u idl v%u.%u lib v%u max_msg_len %u", idl_lib,
        src->service_id, src->idl_version, src->idl_minor_version, src->library_version,
        src->max_msg_len);
    if (src->idl_version != 2) {
        log_msg(ANDROID_LOG_ERROR, "unexpected VSS IDL major version %u", src->idl_version);
        return -1;
    }
    if (qcci.c_struct_len) {
        uint32_t req_len = 0, resp_len = 0;
        int32_t r1 = qcci.c_struct_len(&svc_obj, QMI_IDL_REQUEST, VSS_SET_MODEM_INFO_MSG_ID, &req_len);
        int32_t r2 = qcci.c_struct_len(&svc_obj, QMI_IDL_RESPONSE, VSS_SET_MODEM_INFO_MSG_ID, &resp_len);
        if (r1 || r2 || req_len != sizeof(struct vss_set_modem_info_req) ||
            resp_len != sizeof(struct qmi_response)) {
            log_msg(ANDROID_LOG_ERROR, "IDL msg 0x%04x mismatch: rc %d/%d req %u resp %u",
                VSS_SET_MODEM_INFO_MSG_ID, r1, r2, req_len, resp_len);
            return -1;
        }
    }
    return 0;
}

static unsigned int lookup(uint32_t svc_id, int *rc_out) {
    unsigned int num_entries = 1, num_services = 0;
    struct qmi_idl_service_object svc = svc_obj;
    svc.service_id = svc_id;
    memset(svc_info, 0, sizeof(svc_info));
    int rc = qcci.get_service_list(&svc, svc_info, &num_entries, &num_services);
    if (rc_out) *rc_out = rc;
    if (rc != QMI_NO_ERR || num_entries < 1) return 0;
    return num_services;
}

/* 64 bits: milliseconds overflow a 32-bit long after 24.8 days of uptime. */
static int64_t now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}

static int send_modem_info(qmi_client_type clnt, const char *value, unsigned int timeout_ms,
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

static void usage(void) {
    fprintf(stderr,
            "usage: %s [-s service_id] [-t timeout_ms] [-w wait_ms] [-L idl_lib] 1|0\n"
            "  -s  VSS service id (default: first found of 500, 700)\n"
            "  -t  response timeout, ms (default 5000)\n"
            "  -w  how long to wait for the service to appear, ms (default 3000)\n"
            "  -L  IDL library with vss_qmi_idl_service_object_v02 (default libvss_common_idl.so)\n",
            TAG);
}

struct options {
    const char *idl_lib;
    long service_id; /* < 0: the first of kVssServiceIds found */
    unsigned int timeout_ms;
    unsigned int wait_ms;
    const char *value;
};

static int parse_args(int argc, char **argv, struct options *opts) {
    int opt;
    opts->idl_lib = "libvss_common_idl.so";
    opts->service_id = -1;
    opts->timeout_ms = 5000;
    opts->wait_ms = 3000;
    while ((opt = getopt(argc, argv, "s:t:w:L:h")) != -1) {
        switch (opt) {
            case 's': opts->service_id = strtol(optarg, NULL, 0); break;
            case 't': opts->timeout_ms = (unsigned int)strtoul(optarg, NULL, 0); break;
            case 'w': opts->wait_ms = (unsigned int)strtoul(optarg, NULL, 0); break;
            case 'L': opts->idl_lib = optarg; break;
            default: return -1;
        }
    }
    if (optind != argc - 1 || (strcmp(argv[optind], "1") && strcmp(argv[optind], "0"))) return -1;
    opts->value = argv[optind];
    return 0;
}

/* On success svc_info describes the service found, for qmi_client_init(). */
static int find_service(const uint32_t *ids, unsigned int n_ids, unsigned int wait_ms,
                        uint32_t *service_id) {
    int rc = QMI_SERVICE_ERR;
    int64_t deadline_ms = now_ms() + wait_ms;
    for (;;) {
        for (unsigned int i = 0; i < n_ids; i++) {
            if (lookup(ids[i], &rc)) {
                *service_id = ids[i];
                return 0;
            }
        }
        if (now_ms() >= deadline_ms) break;
        usleep(200 * 1000);
    }
    log_msg(ANDROID_LOG_ERROR, "VSS service not found (last lookup rc %d %s)", rc,
        qcci_err_name(rc));
    return -1;
}

static enum exit_code send_volte_state(uint32_t service_id, const char *value,
                                       unsigned int timeout_ms) {
    svc_obj.service_id = service_id;
    qmi_client_type clnt = NULL;
    int rc = qcci.client_init(svc_info, &svc_obj, NULL, NULL, os_params, &clnt);
    if (rc != QMI_NO_ERR || !clnt) {
        log_msg(ANDROID_LOG_ERROR, "qmi_client_init(service %u) failed: %d %s", service_id, rc,
            qcci_err_name(rc));
        return EXIT_CLIENT_INIT_FAILED;
    }

    struct qmi_response resp = {-1, -1};
    int64_t start_ms = now_ms();
    rc = send_modem_info(clnt, value, timeout_ms, &resp);
    long long elapsed_ms = now_ms() - start_ms;
    qcci.client_release(clnt);

    if (rc != QMI_NO_ERR) {
        log_msg(ANDROID_LOG_ERROR,
            "service %u msg 0x%04x item 0x%08x value \"%s\": send failed %d %s (%lld ms)",
            service_id, VSS_SET_MODEM_INFO_MSG_ID, LGE_MODEM_INFO_SKT_VTCALL_STATE, value, rc,
            qcci_err_name(rc), elapsed_ms);
        return EXIT_SEND_FAILED;
    }
    int ok = resp.result == 0;
    log_msg(ok ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR,
        "service %u msg 0x%04x item 0x%08x value \"%s\": result %d error %d %s (%lld ms)", service_id,
        VSS_SET_MODEM_INFO_MSG_ID, LGE_MODEM_INFO_SKT_VTCALL_STATE, value, resp.result, resp.error,
        qmi_err_name(resp.error), elapsed_ms);
    return ok ? EXIT_OK : EXIT_MODEM_ERROR;
}

int main(int argc, char **argv) {
    struct options opts;
    if (parse_args(argc, argv, &opts)) {
        usage();
        return EXIT_USAGE;
    }
    if (load_qcci() || load_idl(opts.idl_lib)) return EXIT_LOAD_FAILED;

    const uint32_t *ids = kVssServiceIds;
    unsigned int n_ids = sizeof(kVssServiceIds) / sizeof(kVssServiceIds[0]);
    uint32_t wanted = (uint32_t)opts.service_id;
    if (opts.service_id >= 0) {
        ids = &wanted;
        n_ids = 1;
    }
    uint32_t service_id;
    if (find_service(ids, n_ids, opts.wait_ms, &service_id)) return EXIT_NO_SERVICE;
    return send_volte_state(service_id, opts.value, opts.timeout_ms);
}
