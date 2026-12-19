#pragma once
#include_next <ifaddrs.h>

#if defined(__ANDROID__) && __ANDROID_API__ < 24
#include <errno.h>
#include <net/if.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

// API 23 has struct ifaddrs but no libc implementation. OpenDHT selects
// an IPv4 multicast interface; dhtnet and pupnp also read the IP netmask.
// SIOCGIFCONF enumerates IPv4 only. Keep this shim local to that build.
struct jami_ipv4_interface {
    struct ifaddrs entry;
    char name[IFNAMSIZ];
    struct sockaddr address;
    struct sockaddr mask;
};

static inline void freeifaddrs(struct ifaddrs* list)
{
    // All entries and their fields share a single allocation.
    free(list);
}

static inline int getifaddrs(struct ifaddrs** out)
{
    *out = NULL;
    int fd = socket(AF_INET, SOCK_DGRAM | SOCK_CLOEXEC, 0);
    if (fd < 0) return -1;
    struct ifconf config;
    memset(&config, 0, sizeof(config));
    struct ifreq* requests = NULL;
    struct jami_ipv4_interface* rows = NULL;
    int count = 0;
    int used = 0;
    int result = -1;
    int saved = 0;

    if (ioctl(fd, SIOCGIFCONF, &config) < 0) goto done;
    // Leave space for another address while the interface list changes.
    count = config.ifc_len / sizeof(struct ifreq) + 1;
    requests = (struct ifreq*) calloc(count, sizeof(*requests));
    if (!requests) goto done;
    config.ifc_req = requests;
    config.ifc_len = count * sizeof(*requests);
    if (ioctl(fd, SIOCGIFCONF, &config) < 0) goto done;
    count = config.ifc_len / sizeof(*requests);
    if (count > 0) {
        rows = (struct jami_ipv4_interface*) calloc(count, sizeof(*rows));
        if (!rows) goto done;
    }
    for (int i = 0; i < count; ++i) {
        struct ifreq request = requests[i];
        if (request.ifr_addr.sa_family != AF_INET) continue;
        if (ioctl(fd, SIOCGIFFLAGS, &request) < 0) continue;
        rows[used].entry.ifa_flags = (unsigned short) request.ifr_flags;
        if (ioctl(fd, SIOCGIFNETMASK, &request) < 0) continue;
        struct jami_ipv4_interface* row = &rows[used];
        memcpy(row->name, request.ifr_name, IFNAMSIZ - 1);
        row->address = requests[i].ifr_addr;
        row->mask = request.ifr_netmask;
        row->entry.ifa_name = row->name;
        row->entry.ifa_addr = &row->address;
        row->entry.ifa_netmask = &row->mask;
        if (used) rows[used - 1].entry.ifa_next = &row->entry;
        ++used;
    }
    if (used) *out = &rows[0].entry;
    else free(rows);
    result = 0;
done:
    saved = errno;
    free(requests);
    close(fd);
    errno = saved;
    return result;
}
#endif
